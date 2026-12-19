"""gs_motion.py가 구운 모션을 굽힘까지 넣어 3방향으로 그리고 수치를 검사한다.
사용법: python3 tools/preview.py <baked.pkl> <출력폴더> [애니메이션 이름...]"""
import os, pickle, sys
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
sys.path.insert(0, os.path.dirname(__file__))
from pose_fk import draw, metrics, frames, pt
from gs_motion import fk_pose, TORSO, HEAD, inside, build
TIMES = {n: [k[0] for k in a['keys']] for n, a in build().items()}

def full(f):
    p, r, l, it = fk_pose(f)
    p.update(ra=r, la=l, it=it)
    return p

def check(name, fr):
    worst = dict(gap=0, low=99, pen=0)
    rows = []
    for f in fr:
        p = full(f)
        m = metrics(p)
        F = frames(p)
        # 무기·팔이 몸통/머리를 뚫는 정도 (waist 기준으로 되돌려 검사)
        winv = np.linalg.inv(F['body'])
        pen = 0
        for part, pts in (('blade', [(6, 12, z) for z in (-8, -12, -16, -20, -24)]), ('r_fore', [(6, 13, 0)]), ('l_fore', [(-6, 13, 0)])):
            for q in pts:
                w = (winv @ np.append(pt(F[part], q), 1))[:3]
                pen = max(pen, inside(w, TORSO), inside(w, HEAD))
        g = m['gap'] if f['w'] > 0.99 else 0
        worst['gap'] = max(worst['gap'], g)
        worst['low'] = min(worst['low'], m['blade_low'])
        worst['pen'] = max(worst['pen'], pen)
        rows.append((f['t'], g, m['blade_low'], pen))
    return worst, rows

def sheet(name, fr, times, out):
    fig, axes = plt.subplots(3, len(times), figsize=(2.1 * len(times), 6.6))
    for j, t in enumerate(times):
        f = min(fr, key=lambda x: abs(x['t'] - t))
        p = full(f)
        for i, v in enumerate(('front', 'right', 'top')):
            draw(axes[i][j], p, v, f"{name} t={f['t']:.2f} {v}" if i == 0 else v)
    fig.tight_layout()
    fig.savefig(out, dpi=70)
    plt.close(fig)

if __name__ == '__main__':
    baked = pickle.load(open(sys.argv[1], 'rb'))
    outdir = sys.argv[2]; os.makedirs(outdir, exist_ok=True)
    names = sys.argv[3:] or list(baked)
    for n in names:
        fr = baked[n]
        worst, rows = check(n, fr)
        print(f"{n}: 손 간격 최대 {worst['gap']:.2f}px, 칼 최저 높이 {worst['low']:.1f}px, 몸 뚫림 최대 {worst['pen']:.2f}px")
        L = fr[-1]['t']
        ts = sorted(set([0.0] + [k for k in TIMES.get(n, [])] + [L]))
        sheet(n, fr, ts, os.path.join(outdir, n + '.png'))
