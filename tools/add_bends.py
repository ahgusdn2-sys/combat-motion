"""대검 모션에 팔꿈치·무릎 굽힘(bend)을 넣는다. Bendable Cuboids 모드가 있어야 게임에서 보인다.

파일 값 기준(Blockbench 화면 값과 X 부호가 반대):
- 팔 X가 음수일수록 앞/위로 든 것. 팔꿈치를 앞(안쪽)으로 굽히는 bend는 음수.
- 다리 X가 음수일수록 앞으로 내딛은 것. 무릎을 뒤로 굽히는 bend는 양수.
- Bendable Cuboids는 손에 든 무기도 팔뚝을 따라 같이 돌리므로, 굽힌 만큼 rightItem X에서 빼서 칼날 방향을 유지한다.

이미 bend가 들어간 모션은 건너뛴다(두 번 실행해도 보정이 겹치지 않게).
사용법: python3 tools/add_bends.py <player_animations/great_sword.json>
"""
import json
import sys


def times(ch):
    return sorted(ch.keys(), key=float)


def sample(ch, t, axis=0):
    ks = times(ch)
    tf = float(t)
    prev = ks[0]
    for k in ks:
        if float(k) >= tf:
            if k == prev or float(k) == tf:
                return ch[k][axis]
            a, b = float(prev), float(k)
            f = (tf - a) / (b - a)
            return ch[prev][axis] * (1 - f) + ch[k][axis] * f
        prev = k
    return ch[ks[-1]][axis]


def elbow(arm_x_file):
    raised = -arm_x_file  # Blockbench 기준 팔 각도(위로 들수록 큼)
    f = min(max((raised - 40) / 100, 0), 1)
    return -(12 + 28 * f)


def knee(leg_x_file, body_y):
    forward = -leg_x_file
    k = 8 + 0.6 * forward if forward > 0 else 4
    k += 6 * max(-body_y, 0)
    return min(k, 25)


def fmt(t):
    return t


def main(path):
    d = json.load(open(path, encoding="utf-8"))
    for name, anim in d["animations"].items():
        bones = anim["bones"]
        if any("bend" in b for b in bones.values()):
            continue
        ra = bones["rightArm"]["rotation"]
        item = bones["rightItem"]["rotation"]
        body = bones.get("body", {}).get("position", {"0.0": [0, 0, 0]})
        arm_times = sorted(set(times(ra)) | set(times(item)), key=float)
        bend = {t: [round(elbow(sample(ra, t)), 3), 0, 0] for t in arm_times}
        bones["rightArm"]["bend"] = bend
        bones["leftArm"]["bend"] = {t: list(v) for t, v in bend.items()}
        for t in times(item):
            b = elbow(sample(ra, t))
            item[t][0] = round(item[t][0] - b, 4)
        for leg in ("rightLeg", "leftLeg"):
            lr = bones[leg]["rotation"]
            lt = sorted(set(times(lr)) | set(times(body)), key=float)
            bones[leg]["bend"] = {
                t: [round(knee(sample(lr, t), sample(body, t, 1)), 3), 0, 0] for t in lt
            }
    with open(path, "w", encoding="utf-8") as f:
        json.dump(d, f, indent=2, ensure_ascii=False)
        f.write("\n")


if __name__ == "__main__":
    main(sys.argv[1])
