"""대검 모션 생성기.

자세를 '오른손 위치 + 칼날 방향 + 허리·다리'로 적고, 팔 각도는 매 프레임 역운동학으로 푼다.
- 오른손: 오른팔(X·Y·Z)과 팔꿈치 굽힘으로 목표 위치에 닿게 한다.
- 칼: rightItem 회전으로 칼날이 목표 방향을, 날이 휘두르는 쪽을 보게 한다.
- 왼손: 왼팔과 팔꿈치 굽힘으로 오른손 아래 손잡이(폼멜 쪽으로 2.5px)를 잡게 한다.
- 마인크래프트 팔은 어깨에서 손까지 10px라 두 손은 몸 가운데 근처에서만 모인다. 손 목표가 닿지 않으면
  가장 가까운 닿는 위치로 당기고, '칼이 오른쪽에 있는 모습'은 허리 비틀기로 만든다.
- 칼 아랫부분이 땅(발바닥) 밑으로 가면 그 프레임의 칼을 휘두르는 면 안에서 들어 올린다.
- 다리: 무릎을 굽힌 만큼 몸 전체(body)를 내려 낮은 발이 땅에 닿게 한다.
24fps로 구워 PAL용 Bedrock 애니메이션 JSON을 만든다(Blockbench 값의 X·Y 부호를 뒤집어 저장).

사용법: python3 tools/gs_motion.py <출력 json> [미리보기 폴더]
"""
import json
import math
import sys

import numpy as np
from scipy.optimize import minimize
from scipy.spatial.transform import Rotation, Slerp

sys.path.insert(0, __file__.rsplit('/', 1)[0])
from pose_fk import about, tr, pt  # noqa: E402

FPS = 24
HAND_R = (6, 12, 0)
HAND_L = (-6, 12, 0)
GRIP_GAP = -2.5   # 왼손 = 오른손 + GRIP_GAP × 칼날 방향 (음수: 폼멜 쪽)
REACH = 9.2
R_SHOULDER = np.array([5.0, 22, 0])
L_SHOULDER = np.array([-5.0, 22, 0])


def vdir(pitch, yaw):
    """pitch 90 = 위, -90 = 아래. yaw + = 오른쪽, 180 = 뒤."""
    p, y = math.radians(pitch), math.radians(yaw)
    return np.array([math.sin(y) * math.cos(p), math.sin(p), -math.cos(y) * math.cos(p)])


def unit(v):
    return v / np.linalg.norm(v)


# ---------- 부위 행렬 (waist 기준) ----------

def arm_mats(side, rot, elbow):
    piv = (5, 22, 0) if side == 'r' else (-5, 22, 0)
    ex = 6 if side == 'r' else -6
    a = about(piv, rot)
    f = a @ about((ex, 18, 0), (elbow, 0, 0))
    return a, f


TORSO = ((-4.6, 11.5, -2.6), (4.6, 24.5, 2.6))
HEAD = ((-4.6, 24, -4.6), (4.6, 32.6, 4.6))


def inside(p, box, margin=0.0):
    (x1, y1, z1), (x2, y2, z2) = box
    d = min(p[0] - x1, x2 - p[0], p[1] - y1, y2 - p[1], p[2] - z1, z2 - p[2])
    return max(d + margin, 0.0)


def arm_points(side, rot, elbow):
    a, f = arm_mats(side, rot, elbow)
    ex = 6 if side == 'r' else -6
    pts = [pt(a, (ex, 20, 0)), pt(f, (ex, 16, 0)), pt(f, (ex, 13, 0))]
    # 팔 겉면도 몸을 뚫지 않게
    for dx in (-2, 2):
        for dz in (-2, 2):
            pts.append(pt(f, (ex + dx, 13, dz)))
            pts.append(pt(a, (ex + dx, 19, dz)))
    return pts


def solve_arm(side, target, guess, prefer):
    """side 팔의 손을 target(waist 기준)에 닿게 하는 (X, Y, Z, elbow)."""
    hand = HAND_R if side == 'r' else HAND_L
    inward = -1 if side == 'r' else 1

    def cost(q):
        x, y, z, e = q
        _, f = arm_mats(side, (x, y, z), e)
        c = np.sum((pt(f, hand) - target) ** 2) * 4
        c += 0.0004 * ((x - prefer[0]) ** 2 + y ** 2 + (z - prefer[2]) ** 2 + (e - prefer[3]) ** 2)
        if e < 0: c += 0.05 * e * e
        if e > 135: c += 0.05 * (e - 135) ** 2
        if z * inward > 75: c += 0.02 * (z * inward - 75) ** 2
        if z * inward < -35: c += 0.02 * (z * inward + 35) ** 2
        for p in arm_points(side, (x, y, z), e):
            c += 30 * inside(p, TORSO, 0.2) ** 2 + 30 * inside(p, HEAD, 0.2) ** 2
        return c

    best = None
    for g in [guess, prefer]:
        r = minimize(cost, np.array(g, float), method='Powell', options=dict(xtol=1e-3, ftol=1e-6, maxiter=4000))
        if best is None or r.fun < best.fun:
            best = r
    return best.x


def item_euler(forearm, D, E):
    """forearm(waist 기준) 안에서 칼날이 D, 날이 E를 보게 하는 rightItem 회전(Blockbench ZYX 오일러)."""
    D = unit(D)
    E = unit(E - np.dot(E, D) * D)
    cz, cy = -D, -E
    cx = np.cross(cy, cz)
    world = np.column_stack([cx, cy, cz])
    local = forearm[:3, :3].T @ world
    return Rotation.from_matrix(local)


def euler_near(rot, prev):
    """회전을 Blockbench 오일러(Rz·Ry·Rx 순서의 x, y, z)로 바꾸되, 같은 회전의 두 표현 중 직전 프레임에 가까운 쪽을 고른다.
    프레임마다 표현이 바뀌면 게임이 그 사이를 선형 보간하면서 칼이 엉뚱하게 한 바퀴 돈다."""
    e = rot.as_euler('xyz', degrees=True)
    cands = [e, np.array([e[0] + 180, 180 - e[1], e[2] + 180])]
    if prev is None:
        return min(cands, key=lambda c: np.abs((c + 180) % 360 - 180).sum())
    best = None
    for c in cands:
        c = np.array([unwrap(a, b) for a, b in zip(prev, c)])
        if best is None or np.abs(c - prev).sum() < np.abs(best - prev).sum():
            best = c
    return best


def reach_fix(H, D):
    """두 팔이 모두 닿고 몸·머리 밖인, H에 가장 가까운 오른손 위치."""
    H = np.asarray(H, float)

    def bad(X):
        L = X + GRIP_GAP * D
        c = max(np.linalg.norm(X - R_SHOULDER) - REACH, 0) ** 2 + max(np.linalg.norm(L - L_SHOULDER) - REACH, 0) ** 2
        for q in (X, L):
            c += inside(q, TORSO, 1.6) ** 2 + inside(q, HEAD, 1.6) ** 2
        return c

    if bad(H) < 1e-6:
        return H
    f = lambda X: np.sum((X - H) ** 2) * 0.01 + 50 * bad(X)  # noqa: E731
    starts = [H, np.array([min(max(H[0], -1), 3), H[1], min(H[2], -6)]),
              np.array([1.0, min(max(H[1], 13), 30), -6.5])]
    best = None
    for x0 in starts:
        r = minimize(f, x0, method='Nelder-Mead', options=dict(xatol=1e-3, fatol=1e-9, maxiter=4000))
        if best is None or r.fun < best.fun:
            best = r
    return best.x


def waist_rot(w):
    return about((0, 12, 0), w)[:3, :3]


# ---------- 키 보간 ----------

EASE = {
    'lin': lambda u: u,
    'in': lambda u: u * u,
    'out': lambda u: 1 - (1 - u) ** 2,
    'inout': lambda u: 0.5 - 0.5 * math.cos(math.pi * u),
    'snap': lambda u: 1 - (1 - u) ** 3,
}

POSE_KEYS = ('wx', 'wy', 'wz', 'rl', 'll', 'kr', 'kl', 'bz')


def lerp(a, b, u):
    return a + (b - a) * u


def blade_frame(k, N):
    D = unit(np.asarray(k['D'], float))
    E = np.cross(N, D)
    if np.linalg.norm(E) < 1e-3:
        E = np.array([0, 0, -1.0])
    E = unit(E)
    return np.column_stack([np.cross(E, D), E, D])


def sample_target(keys, t):
    """keys: [(time, key, ease_into)] -> 보간된 목표 자세."""
    for i in range(len(keys) - 1):
        t0, a, _ = keys[i]
        t1, b, ease = keys[i + 1]
        if t0 <= t <= t1:
            u = EASE[ease]((t - t0) / (t1 - t0)) if t1 > t0 else 1
            out = {k: lerp(a.get(k, 0), b.get(k, 0), u) for k in POSE_KEYS}
            out['H'] = lerp(np.asarray(a['H'], float), np.asarray(b['H'], float), u)
            ra = Rotation.from_matrix(blade_frame(a, a['N']))
            rb = Rotation.from_matrix(blade_frame(b, b['N']))
            m = Slerp([0, 1], Rotation.concatenate([ra, rb]))([u]).as_matrix()[0]
            out['D'], out['E'] = m[:, 2], m[:, 1]
            out['grip'] = lerp(a.get('grip', 1), b.get('grip', 1), u)
            return out
    return None


# ---------- 굽기 ----------

def body_drop(p):
    """무릎·다리 각도 때문에 뜬 발을 땅에 붙이는 body y(음수 = 몸을 내림)."""
    from pose_fk import frames as fk
    q = dict(arm=0, larm=0, az=0, laz=0, elbow=0, lelbow=0, item=0, wx=0, wy=0, head=(0, 0, 0),
             rl=p['rl'], ll=p['ll'], kr=p['kr'], kl=p['kl'])
    f = fk(q)
    low = min(min(pt(f['r_shin'], (x, 0, z))[1] for x in (0, 3.8) for z in (-2, 2)),
              min(pt(f['l_shin'], (x, 0, z))[1] for x in (-3.8, 0) for z in (-2, 2)))
    return -low


def blade_low_world(tgt, wrot, H, D, E):
    """칼날(가드~칼끝, 폭 ±3.25px) 가장 낮은 점의 발바닥 기준 높이. H·D·E는 waist 기준."""
    by = body_drop(dict(rl=tgt['rl'], ll=tgt['ll'], kr=tgt['kr'], kl=tgt['kl']))
    M = tr([0, by, tgt['bz']]) @ about((0, 12, 0), wrot)
    D, E = unit(D), unit(E)
    return min(pt(M, H + D * d + E * e)[1] for d in (7, 17, 27) for e in (-3.25, 3.25))


def actual_low(tgt, wrot, r, l, it):
    from pose_fk import metrics
    p = dict(wx=wrot[0], wy=wrot[1], wz=wrot[2], head=(0, 0, 0), rl=tgt['rl'], ll=tgt['ll'],
             kr=tgt['kr'], kl=tgt['kl'], bz=tgt['bz'], ra=r, la=l, it=it)
    p['by'] = body_drop(p)
    return metrics(p)['blade_low']


def unwrap(prev, cur):
    if prev is None:
        return cur
    return prev + (cur - prev + 180) % 360 - 180


def bake(anim):
    keys = anim['keys']
    length = keys[-1][0]
    n = int(round(length * FPS))
    frames = []
    prev = dict(r=(30, 0, -10, 40), l=(30, 0, 10, 40), item=None)
    for i in range(n + 1):
        t = min(i / FPS, length)
        tgt = sample_target(keys, t)
        wrot = (tgt['wx'], tgt['wy'], tgt['wz'])
        W = waist_rot(wrot)
        D = W.T @ tgt['D']
        E = W.T @ tgt['E']
        for _ in range(16):  # 칼이 땅 밑으로 가면 휘두르는 면 안에서 들어 올린다(실제 팔 자세로 확인)
            H = reach_fix(tgt['H'], D)
            r = solve_arm('r', H, prev['r'], (prev['r'][0], 0, -15, 45))
            _, rf = arm_mats('r', tuple(r[:3]), r[3])
            irot = item_euler(rf, D, E)
            it = euler_near(irot, prev['item'])
            rh = pt(rf, HAND_R)
            lt = rh + GRIP_GAP * unit(D)
            lq = solve_arm('l', lt, prev['l'], (prev['l'][0], 0, 15, 45))
            low = actual_low(tgt, wrot, r, lq, it)
            if low >= 0.3:
                break
            axis = unit(np.cross(D, E))  # 휘두르는 면 안에서 칼끝이 올라가는 쪽으로 4°씩
            ups = [Rotation.from_rotvec(sg * axis * math.radians(4)) for sg in (1, -1)]
            rot = max(ups, key=lambda q: (W @ q.apply(D))[1])
            D, E = rot.apply(D), rot.apply(E)
        frames.append(dict(t=t, waist=wrot, r=r, l=lq, item=it, irot=irot, tgt=tgt))
        prev = dict(r=tuple(r), l=tuple(lq), item=it)
    return frames


def blend_rest(frames, fade_in, fade_out):
    """처음과 끝은 바닐라 자세(모두 0)에서 이어지게 각도 공간에서 섞는다."""
    length = frames[-1]['t']
    for f in frames:
        t = f['t']
        w = 1.0
        if fade_in > 0 and t < fade_in:
            w = EASE['inout'](t / fade_in)
        if fade_out > 0 and t > length - fade_out:
            w = min(w, EASE['inout']((length - t) / fade_out))
        f['w'] = w
    prev = None
    for f in frames:  # 무기는 회전 자체를 섞어서(오일러 값을 곱하지 않고) 바닐라 자세로 이어지게
        q = Slerp([0, 1], Rotation.concatenate([Rotation.identity(), f['irot']]))([f['w']])[0]
        f['item_out'] = euler_near(q, prev if prev is not None else np.zeros(3))
        prev = f['item_out']
    return frames


def to_channels(frames):
    ch = {k: {} for k in ('rightArm', 'leftArm', 'rightItem', 'waist', 'head', 'rightLeg', 'leftLeg', 'body')}
    bend = {'rightArm': {}, 'leftArm': {}, 'rightLeg': {}, 'leftLeg': {}}
    for f in frames:
        w = f['w']
        g = f['tgt']
        key = f"{round(f['t'], 4)}"
        s = lambda v: round(float(v) * w, 3)  # noqa: E731
        wx, wy, wz = f['waist']
        rl, ll, kr, kl = g['rl'], g['ll'], g['kr'], g['kl']
        drop = body_drop(dict(rl=rl * w, ll=ll * w, kr=kr * w, kl=kl * w))
        # 파일 값 = Blockbench 값에서 X·Y 부호 반전
        ch['rightArm'][key] = [-s(f['r'][0]), -s(f['r'][1]), s(f['r'][2])]
        ch['leftArm'][key] = [-s(f['l'][0]), -s(f['l'][1]), s(f['l'][2])]
        io = f['item_out']
        ch['rightItem'][key] = [-round(float(io[0]), 3), -round(float(io[1]), 3), round(float(io[2]), 3)]
        ch['waist'][key] = [-s(wx), -s(wy), s(wz)]
        ch['head'][key] = [-s(-0.7 * wx), -s(-0.75 * wy), s(-0.7 * wz)]
        ch['rightLeg'][key] = [-s(rl), 0, s(3)]
        ch['leftLeg'][key] = [-s(ll), 0, s(-3)]
        ch['body'][key] = [0, round(drop, 3), s(g['bz'])]
        bend['rightArm'][key] = [-s(f['r'][3]), 0, 0]
        bend['leftArm'][key] = [-s(f['l'][3]), 0, 0]
        bend['rightLeg'][key] = [s(kr), 0, 0]
        bend['leftLeg'][key] = [s(kl), 0, 0]
    bones = {}
    for k, v in ch.items():
        bones[k] = {'position': v} if k == 'body' else {'rotation': v}
    for k, v in bend.items():
        bones[k]['bend'] = v
    return bones


def fk_pose(f):
    """검증 그림용 pose_fk 자세."""
    w = f['w']
    g = f['tgt']
    p = dict(wx=f['waist'][0] * w, wy=f['waist'][1] * w, wz=f['waist'][2] * w,
             head=(-0.7 * f['waist'][0] * w, -0.75 * f['waist'][1] * w, -0.7 * f['waist'][2] * w),
             rl=g['rl'] * w, ll=g['ll'] * w, kr=g['kr'] * w, kl=g['kl'] * w, bz=g['bz'] * w)
    p['by'] = body_drop(p)
    return p, [v * w for v in f['r']], [v * w for v in f['l']], list(f['item_out'])


# ---------- 자세 ----------

def K(H, D, wx=0, wy=0, wz=0, rl=0, ll=0, kr=0, kl=0, bz=0, N=None):
    return dict(H=H, D=D, wx=wx, wy=wy, wz=wz, rl=rl, ll=ll, kr=kr, kl=kl, bz=bz, N=N)


def plane(a, b):
    return unit(np.cross(a, b))


def build():
    A = {}
    # 공통: 칼을 몸 앞에 세운 대기 자세(처음·끝 섞기용)
    UP, FWD = vdir(90, 0), vdir(0, 0)
    N_V = plane(vdir(100, 0), vdir(-35, 0))     # 세로 내려베기 면(위 → 앞 → 아래)
    # 면은 휘두르는 경로 위의 180° 미만으로 떨어진 두 방향으로 정한다(짧은 쪽이 등 뒤로 넘어가지 않게).
    N_RISE = plane(vdir(-45, 170), vdir(-60, 0))  # 올려베기 면(뒤 아래 → 앞 아래 → 위)

    def guard(N, **kw):
        return K((1, 18.5, -6.2), vdir(55, 5), N=N, **kw)

    # 1) 내려베기: 오른쪽 머리 옆으로 칼을 세워 들었다가 앞 땅 근처까지 내려벤다.
    ready = guard(N_V, rl=-3, ll=5, kr=6, kl=8)
    raise_ = K((1.5, 27.5, -6.4), vdir(115, 10), wx=6, wy=-28, rl=-6, ll=10, kr=10, kl=14, N=N_V)
    mid = K((1.5, 22, -8.5), vdir(30, 4), wx=-8, wy=-8, rl=-14, ll=22, kr=10, kl=26, bz=-0.4, N=N_V)
    hit = K((1.5, 16.5, -7), vdir(-32, 0), wx=-20, wy=4, rl=-18, ll=28, kr=12, kl=34, bz=-0.8, N=N_V)
    A['gs_overhead_slash'] = dict(fade_in=0.18, fade_out=0.3, keys=[
        (0.0, ready, 'lin'), (0.18, ready, 'inout'), (0.78, raise_, 'inout'),
        (0.86, mid, 'in'), (0.92, hit, 'out'), (1.22, hit, 'lin'),
        (1.8, guard(N_V), 'inout')])

    # 2) 가로베기: 허리를 오른쪽으로 감았다가 왼쪽 끝까지 가슴 높이로 휘두른다.
    N_H = np.array([0, 1.0, 0])
    w_ready = guard(N_V, rl=-6, ll=10, kr=10, kl=12)
    w_wind = K((3, 19.5, -6.5), vdir(8, 100), wy=-62, rl=-12, ll=16, kr=18, kl=22, N=N_H)
    w_mid = K((1.4, 19, -8.2), vdir(2, 0), wy=-5, wx=-6, rl=-14, ll=18, kr=18, kl=24, bz=-0.4, N=N_H)
    w_hit = K((-1.4, 19, -6.5), vdir(0, -95), wy=52, wx=-8, rl=-14, ll=18, kr=18, kl=24, bz=-0.4, N=N_H)
    A['gs_wide_slash'] = dict(fade_in=0.18, fade_out=0.3, keys=[
        (0.0, w_ready, 'lin'), (0.18, w_ready, 'inout'), (0.8, w_wind, 'inout'),
        (0.87, w_mid, 'in'), (0.95, w_hit, 'out'), (1.25, w_hit, 'lin'),
        (1.85, guard(N_V), 'inout')])

    # 3) 올려베기: 오른쪽 뒤 아래로 칼을 끌어 내렸다가 앞 위로 걷어 올린다.
    r_ready = guard(N_V, rl=-3, ll=6, kr=8, kl=10)
    r_low = K((2.8, 16.5, -5), vdir(-26, 150), wx=-14, wy=-38, rl=-10, ll=16, kr=20, kl=26, N=N_RISE)
    r_sweep = K((2.2, 16.8, -6), vdir(-14, 85), wx=-13, wy=-26, rl=0, ll=10, kr=20, kl=20, bz=-0.15, N=N_RISE)
    r_mid = K((1.4, 17, -7), vdir(-4, 10), wx=-12, wy=-10, rl=8, ll=4, kr=18, kl=14, bz=-0.3, N=N_RISE)
    r_hit = K((1.7, 26.5, -7.4), vdir(68, -4), wx=8, wy=18, rl=16, ll=-8, kr=14, kl=8, bz=-0.4, N=N_RISE)
    r_side = K((3, 17, -6.5), vdir(-12, 95), wx=-8, wy=-24, rl=-6, ll=12, kr=14, kl=18, N=N_RISE)
    A['gs_rising_slash'] = dict(fade_in=0.18, fade_out=0.3, keys=[
        (0.0, r_ready, 'lin'), (0.18, r_ready, 'inout'), (0.5, r_side, 'in'), (0.76, r_low, 'out'),
        (0.8, r_sweep, 'in'), (0.85, r_mid, 'lin'), (0.92, r_hit, 'out'), (1.2, r_hit, 'lin'),
        (1.75, guard(N_V), 'inout')])

    # 모으기 1: 낮게 웅크리고 칼을 오른쪽 어깨에 메어 날을 뒤로 눕힌다.
    c1 = K((2.5, 26, -6.4), vdir(30, 125), wx=-10, wy=-32, rl=-22, ll=26, kr=26, kl=46, N=N_V)
    A['gs_charge'] = dict(fade_in=0.15, fade_out=0, hold=True, keys=[
        (0.0, guard(N_V), 'lin'), (0.15, guard(N_V), 'inout'), (0.6, c1, 'inout')])
    # 모아베기: 어깨에서 머리 위로 치켜든 뒤 앞 땅까지 내려찍는다.
    c1_up = K((1, 27.5, -6.4), vdir(112, 8), wx=2, wy=-14, rl=-24, ll=30, kr=24, kl=44, N=N_V)
    c1_mid = K((1.4, 22.2, -8.5), vdir(25, 2), wx=-14, wy=-2, rl=-28, ll=38, kr=14, kl=48, bz=-0.6, N=N_V)
    c1_hit = K((1.5, 16.5, -7), vdir(-30, 0), wx=-26, wy=2, rl=-32, ll=42, kr=10, kl=54, bz=-1, N=N_V)
    A['gs_charged_slash'] = dict(fade_in=0, fade_out=0.3, keys=[
        (0.0, c1, 'lin'), (0.18, c1_up, 'inout'), (0.24, c1_mid, 'in'), (0.3, c1_hit, 'out'),
        (0.65, c1_hit, 'lin'), (1.5, guard(N_V), 'inout')])

    # 모으기 2: 몸을 옆으로 돌려 서서 칼을 오른쪽에 곧게 세운다.
    N_D = plane(vdir(112, 35), vdir(30, -5))
    c2 = K((2.2, 22, -5.8), vdir(84, 4), wx=-4, wy=-74, rl=-24, ll=26, kr=30, kl=30, N=N_D)
    A['gs_strong_charge'] = dict(fade_in=0, fade_out=0, hold=True, keys=[
        (0.0, c1_hit, 'lin'), (0.65, c2, 'inout')])
    # 강모아베기: 세운 칼을 오른쪽 위에서 왼쪽 아래로 크게 비스듬히 벤다.
    c2_up = K((2.6, 26, -6.3), vdir(112, 35), wx=4, wy=-60, rl=-24, ll=28, kr=28, kl=30, N=N_D)
    c2_mid = K((0.5, 21.5, -8), vdir(30, -5), wx=-10, wy=-15, wz=-8, rl=-26, ll=34, kr=18, kl=40, bz=-0.6, N=N_D)
    c2_hit = K((0.7, 17, -6.6), vdir(-35, -40), wx=-20, wy=38, wz=-10, rl=-30, ll=38, kr=14, kl=48, bz=-1, N=N_D)
    A['gs_strong_charged_slash'] = dict(fade_in=0, fade_out=0.3, keys=[
        (0.0, c2, 'lin'), (0.2, c2_up, 'inout'), (0.28, c2_mid, 'in'), (0.36, c2_hit, 'out'),
        (0.75, c2_hit, 'lin'), (1.65, guard(N_V), 'inout')])

    # 모으기 3(참모으기): 뒤로 젖히며 칼을 머리 위 높이 들어 날을 등 뒤로 넘긴다.
    c3 = K((1, 27.8, -6.4), vdir(122, 6), wx=16, wy=-14, rl=-26, ll=30, kr=16, kl=34, bz=0.5, N=N_V)
    A['gs_true_charge'] = dict(fade_in=0, fade_out=0, hold=True, keys=[
        (0.0, c2_hit, 'lin'), (0.7, c3, 'inout')])
    # 참모아베기: 짧게 한 번 내려친 뒤 다시 치켜들어 온몸으로 땅까지 내려찍는다.
    t_hit1 = K((1.5, 19.5, -8.3), vdir(5, 0), wx=-8, wy=0, rl=-26, ll=32, kr=16, kl=36, bz=-0.3, N=N_V)
    t_up = K((1, 27.8, -6.4), vdir(118, 6), wx=12, wy=-12, rl=-28, ll=34, kr=18, kl=36, N=N_V)
    t_mid = K((1.4, 22.2, -8.5), vdir(22, 2), wx=-16, wy=-2, rl=-32, ll=42, kr=12, kl=52, bz=-0.7, N=N_V)
    t_hit2 = K((1.4, 16.5, -7), vdir(-30, 0), wx=-30, wy=2, rl=-36, ll=46, kr=10, kl=58, bz=-1, N=N_V)
    A['gs_true_charged_slash'] = dict(fade_in=0, fade_out=0.3, keys=[
        (0.0, c3, 'lin'), (0.1, t_hit1, 'out'), (0.18, t_hit1, 'lin'), (0.62, t_up, 'inout'),
        (0.7, t_mid, 'in'), (0.76, t_hit2, 'out'), (1.2, t_hit2, 'lin'), (2.05, guard(N_V), 'inout')])
    return A


def main(out, preview=None):
    anims = build()
    data = {'format_version': '1.8.0', 'animations': {}}
    baked = {}
    for name, a in anims.items():
        if a['fade_out'] > 0:  # 대기 자세까지 돌아온 뒤에 바닐라 자세로 섞는다
            last_t, last_k, _ = a['keys'][-1]
            a['keys'] = a['keys'] + [(round(last_t + a['fade_out'], 4), last_k, 'lin')]
        fr = blend_rest(bake(a), a['fade_in'], a['fade_out'])
        baked[name] = fr
        entry = {}
        if a.get('hold'):
            entry['loop'] = 'hold_on_last_frame'
        entry['animation_length'] = round(fr[-1]['t'], 4)
        entry['bones'] = to_channels(fr)
        data['animations'][name] = entry
    data['parents'] = {'rightArm': 'waist', 'leftArm': 'waist', 'head': 'waist', 'torso': 'waist'}
    data['model'] = {'waist': {'pivot': [0, 12, 0]}}
    with open(out, 'w', encoding='utf-8') as f:
        json.dump(data, f, indent=1)
        f.write('\n')
    if preview:
        import pickle
        with open(preview, 'wb') as f:
            pickle.dump({k: v for k, v in baked.items()}, f)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
