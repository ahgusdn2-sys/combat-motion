# 작업 규칙

- 모션 파일과 무브셋 파일(`data/combat_motion/movesets/*.json`)의 틱 값(length·chain·hits.tick·slashes.tick)은 항상 함께 맞춘다.
- 무기 아이템은 해당 무기 종류 태그와 `combat_motion:combat_weapons` 태그에 모두 들어가야 한다(클라이언트가 이 태그로 좌클릭을 가져감).
- Player Animation Library는 jar 안에 묶지 않는다(라이브러리가 그런 경우 강제 종료함). 의존성 선언만 한다.
- 판정·데미지는 서버에서만 처리하고, 클라이언트는 공격 요청과 모션 재생만 한다.
- PAL은 클라이언트 코드(`client` 패키지)에서만 참조한다. 서버에는 PAL이 없을 수 있다.
- PAL 의존성은 transitive = false로 가져온다(PAL이 끌고 오는 gson·netty 등 버전이 마인크래프트 고정 버전과 충돌함).
- 26.3 API 메모: 설정 종류는 `ModConfig.Type.SYNCED`(SERVER 없음), 팔 휘두르기는 `swing(hand, SwingAnimation.DEFAULT, true)`, `Entity.invulnerableTime`은 private이라 `META-INF/accesstransformer.cfg`로 연다.
- 베기 이펙트는 바닐라 SWEEP_ATTACK(카메라를 향하는 그림이라 방향이 안 맞음)을 쓰지 않고, 클라이언트의 `SlashParticle`이 타격 틱에 휘두르는 면을 따라 그린다. 텍스처는 `textures/particle/slash/r_*`(왼→오), `l_*`(좌우 반전)이고 `assets/minecraft/atlases/particles.json`으로 파티클 아틀라스에 넣는다.
- 모션 파일 규칙: Blockbench 원본은 `blockbench/`에 두고, Bedrock 애니메이션으로 내보낸 뒤 뼈 이름 `root`를 `body`로 바꾸고 `parents`(팔·머리·torso → waist)와 `model`(waist 피벗 [0,12,0])을 붙여 `player_animations/`에 넣는다. 애니메이션 이름이 곧 `combat_motion:<이름>` ID다.
- 모으기처럼 `hold_on_last_frame` 모션은 PAL 컨트롤러를 멈춰 두므로, 다음 모션 재생 전에 `unpause()`를 호출한다.
- 대검 모델과 재질별 텍스처는 `tools/great_sword_texture.py`가 만든다(64×64, 면마다 1:1 픽셀, 팔레트는 바닐라 검 텍스처 기준). 모양이나 색을 바꿀 때는 이 스크립트를 고쳐 다시 실행한다. 바닐라 텍스처 파일 자체는 저장소에 넣지 않는다.
- Blockbench에서 텍스처 해상도가 16이 아니면 면 UV는 텍스처 픽셀 단위로 넣는다(모델 JSON에는 픽셀/4처럼 0~16으로 환산).
- 빌드된 jar는 Actions가 `builds` 브랜치에 올린다. 거기서 받아 사용자의 BrookTrail `mods` 폴더에 넣는다(E:/Users/NRCK-Joo/curseforge/minecraft/Instances/BrookTrail/mods).
- 몸 전체를 내리는 body 위치는 y -1~+1, z -1~+1 안에서만 쓴다(크게 내리면 게임에서 다리가 바닥에 묻히거나 몸이 떠 보임). 웅크림은 다리 각도로 표현한다.
- 두 손 무기 모션: 양팔은 항상 손잡이로 모이게 대칭(오른팔 Z -28, 왼팔 Z +28, 왼팔 X는 오른팔보다 4 작게)으로 두고, 옆·대각 방향은 waist Y 비틀기로 만든다. 팔마다 다른 방향을 주면 손이 떨어지고 팔이 몸을 뚫는다.
- PAL의 bend(팔꿈치·무릎 굽힘)는 Bendable Cuboids(모드 ID `bendable_cuboids`, 클라이언트 필수 의존성)가 있어야 그려진다. bend 키프레임은 `[값, 0, 0]` 배열로 쓴다. 파일 값 기준 팔꿈치를 앞으로 굽히면 음수, 무릎을 뒤로 굽히면 양수다.
- Bendable Cuboids는 손에 든 무기도 팔뚝 굽힘만큼 같이 돌리므로 rightItem X에서 그만큼 빼서 칼날 방향을 유지한다. 대검은 `tools/add_bends.py`로 넣는다(Blockbench에서 다시 내보낸 뒤 실행).
