# 작업 규칙

- 모션 파일과 `ComboMoves.java`의 틱 값(길이·타격·연결)은 항상 함께 맞춘다.
- Player Animation Library는 jar 안에 묶지 않는다(라이브러리가 그런 경우 강제 종료함). 의존성 선언만 한다.
- 판정·데미지는 서버에서만 처리하고, 클라이언트는 공격 요청과 모션 재생만 한다.
- PAL은 클라이언트 코드(`client` 패키지)에서만 참조한다. 서버에는 PAL이 없을 수 있다.
- PAL 의존성은 transitive = false로 가져온다(PAL이 끌고 오는 gson·netty 등 버전이 마인크래프트 고정 버전과 충돌함).
- 26.3 API 메모: 설정 종류는 `ModConfig.Type.SYNCED`(SERVER 없음), 팔 휘두르기는 `swing(hand, SwingAnimation.DEFAULT, true)`, `Entity.invulnerableTime`은 private이라 `META-INF/accesstransformer.cfg`로 연다.
- 베기 이펙트는 바닐라 SWEEP_ATTACK(카메라를 향하는 그림이라 방향이 안 맞음)을 쓰지 않고, 클라이언트의 `SlashParticle`이 타격 틱에 휘두르는 면을 따라 그린다. 텍스처는 `textures/particle/slash/r_*`(왼→오), `l_*`(좌우 반전)이고 `assets/minecraft/atlases/particles.json`으로 파티클 아틀라스에 넣는다.
