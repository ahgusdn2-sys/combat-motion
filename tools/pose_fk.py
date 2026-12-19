"""플레이어 대검 자세의 위치 계산과 검증 그림.

자세 값은 Blockbench 화면 기준(도 단위)이다.
- 팔·다리 X +: 앞으로 듦 / 내딛음, waist X +: 뒤로 젖힘, waist Y +: 왼쪽으로 비틂, waist Z +: 오른쪽으로 기울임(위에서 본 화면 기준 시계).
- elbow +: 팔꿈치를 앞으로 굽힘, knee +: 무릎을 뒤로 굽힘(둘 다 Bendable Cuboids가 있어야 게임에서 보인다).
- 오른팔 Z -는 몸 안쪽, 왼팔 Z +는 몸 안쪽.
좌표: 앞 -Z, 오른쪽 +X, 위 +Y, 단위는 픽셀(16 = 1블록).
"""
import math
import numpy as np

def rx(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]])

def ry(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1]])

def rz(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]])

def tr(v):
    m = np.eye(4); m[:3, 3] = v; return m

def euler(r):
    return rz(r[2]) @ ry(r[1]) @ rx(r[0])

def about(pivot, rot):
    return tr(pivot) @ euler(rot) @ tr([-p for p in pivot])

# 모델 상자 (Blockbench steve_greatsword와 같다)
BOX = {
    'body': ((-4, 12, -2), (4, 24, 2)), 'head': ((-4, 24, -4), (4, 32, 4)),
    'r_upper': ((4, 18, -2), (8, 24, 2)), 'r_fore': ((4, 12, -2), (8, 18, 2)),
    'l_upper': ((-8, 18, -2), (-4, 24, 2)), 'l_fore': ((-8, 12, -2), (-4, 18, 2)),
    'r_thigh': ((-0.1, 6, -2), (3.9, 12, 2)), 'r_shin': ((-0.1, 0, -2), (3.9, 6, 2)),
    'l_thigh': ((-3.9, 6, -2), (0.1, 12, 2)), 'l_shin': ((-3.9, 0, -2), (0.1, 6, 2)),
    'pommel': ((5.25, 11.25, 1.5), (6.75, 12.75, 3)), 'grip': ((5.5, 11.5, -5.5), (6.5, 12.5, 1.5)),
    'guard': ((5, 7.25, -7), (7, 16.75, -5.5)), 'blade': ((5.5, 8.75, -26.5), (6.5, 15.25, -7)),
}
LEFT_GRIP = (6, 12, 2.5)    # 왼손이 잡을 손잡이 위치(무기 기준, 오른손에서 폼멜 쪽 2.5px)
TIP = (6, 12, -26.5)

def frames(p):
    """p: 자세 dict -> 부위별 4x4 행렬."""
    root = tr([0, p.get('by', 0), p.get('bz', 0)])
    waist = root @ about((0, 12, 0), (p['wx'], p['wy'], p.get('wz', 0)))
    head_rot = p['head']
    head = waist @ about((0, 24, 0), head_rot)
    if 'ra' in p:  # 팔·무기 회전을 그대로 받는 경우: ra/la = (X, Y, Z, 팔꿈치), it = (X, Y, Z)
        ra = waist @ about((5, 22, 0), tuple(p['ra'][:3]))
        la = waist @ about((-5, 22, 0), tuple(p['la'][:3]))
        rf = ra @ about((6, 18, 0), (p['ra'][3], 0, 0))
        lf = la @ about((-6, 18, 0), (p['la'][3], 0, 0))
        item = rf @ about((6, 12, 0), tuple(p['it']))
    else:
        ra = waist @ about((5, 22, 0), (p['arm'], p.get('ray', 0), -p['az']))
        la = waist @ about((-5, 22, 0), (p['larm'], p.get('lay', 0), p['laz']))
        rf = ra @ about((6, 18, 0), (p['elbow'], 0, 0))
        lf = la @ about((-6, 18, 0), (p['lelbow'], 0, 0))
        item = rf @ about((6, 12, 0), (p['item'], 0, 0))
    rl = root @ about((1.9, 12, 0), (p['rl'], 0, 3))
    ll = root @ about((-1.9, 12, 0), (p['ll'], 0, -3))
    rs = rl @ about((1.9, 6, 0), (-p['kr'], 0, 0))
    ls = ll @ about((-1.9, 6, 0), (-p['kl'], 0, 0))
    return dict(body=waist, head=head, r_upper=ra, r_fore=rf, l_upper=la, l_fore=lf,
                r_thigh=rl, r_shin=rs, l_thigh=ll, l_shin=ls,
                pommel=item, grip=item, guard=item, blade=item)

def pt(m, v):
    return (m @ np.array([v[0], v[1], v[2], 1.0]))[:3]

def metrics(p):
    f = frames(p)
    rh = pt(f['r_fore'], (6, 12, 0))
    lh = pt(f['l_fore'], (-6, 12, 0))
    lg = pt(f['grip'], LEFT_GRIP)
    tip = pt(f['blade'], TIP)
    hilt = pt(f['grip'], (6, 12, -6))
    d = tip - hilt; d = d / np.linalg.norm(d)
    feet = min(pt(f['r_shin'], (2, 0, 0))[1], pt(f['l_shin'], (-2, 0, 0))[1])
    lowest = min(pt(f['blade'], (x, y, z))[1] for x in (5.5, 6.5) for y in (8.75, 15.25) for z in (-7, -26.5))
    return dict(right_hand=rh, left_hand=lh, gap=float(np.linalg.norm(lh - lg)), tip=tip,
                blade_dir=d, blade_low=lowest - feet, feet=feet)

def cuboid_faces(m, a, b):
    (x1, y1, z1), (x2, y2, z2) = a, b
    c = [pt(m, (x, y, z)) for x in (x1, x2) for y in (y1, y2) for z in (z1, z2)]
    idx = [(0, 1, 3, 2), (4, 5, 7, 6), (0, 1, 5, 4), (2, 3, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5)]
    return [[c[i] for i in q] for q in idx]

COLOR = {'body': '#3aa6a6', 'head': '#c8a27a', 'r_upper': '#3aa6a6', 'r_fore': '#c8a27a',
         'l_upper': '#2e8888', 'l_fore': '#a8865f', 'r_thigh': '#3b3b9e', 'r_shin': '#3b3b9e',
         'l_thigh': '#30307f', 'l_shin': '#30307f', 'pommel': '#d4a020', 'grip': '#6b4a1e',
         'guard': '#888', 'blade': '#cfd6dc'}

VIEWS = {  # 화면 가로축, 세로축, 보는 사람 쪽 깊이
    'front': (lambda v: -v[0], lambda v: v[1], lambda v: -v[2]),
    'right': (lambda v: -v[2], lambda v: v[1], lambda v: v[0]),
    'top': (lambda v: v[0], lambda v: -v[2], lambda v: v[1]),
}

def draw(ax, p, view, title=None):
    from matplotlib.patches import Polygon
    f = frames(p)
    hx, hy, dz = VIEWS[view]
    polys = []
    for name, (a, b) in BOX.items():
        for face in cuboid_faces(f[name], a, b):
            depth = sum(dz(v) for v in face) / 4
            polys.append((depth, [(hx(v), hy(v)) for v in face], COLOR[name]))
    polys.sort(key=lambda t: t[0])
    for _, xy, col in polys:
        ax.add_patch(Polygon(xy, closed=True, fc=col, ec='black', lw=0.4))
    if view != 'top':
        ax.axhline(min(pt(f['r_shin'], (2, 0, 0))[1], pt(f['l_shin'], (-2, 0, 0))[1]), color='#7a5', lw=1)
    ax.set_xlim(-34, 34); ax.set_ylim(-14, 54) if view != 'top' else ax.set_ylim(-34, 34)
    ax.set_aspect('equal'); ax.set_xticks([]); ax.set_yticks([])
    if title: ax.set_title(title, fontsize=8)
