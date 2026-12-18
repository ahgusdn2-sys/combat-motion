# Combat Motion

Epic Fight 스타일의 한손검 3타 콤보 모드 (Minecraft 26.3 / NeoForge 26.3.0.119).

- 바닐라 검(태그 `minecraft:swords`)을 들고 좌클릭하면 1타 대각 내려베기 → 2타 가로베기 → 3타 점프 내려찍기.
- 판정·데미지는 서버가 처리하고, 모션은 주변 플레이어 모두에게 보입니다.
- 모션 재생에 [Player Animation Library](https://modrinth.com/mod/player-animation-library) 26.3판이 필요합니다(클라이언트만).

## 수치 바꾸기
`config` 폴더의 `combat_motion` 설정 파일(멀티 서버는 서버 쪽 파일, 접속자에게 자동 동기화)에서 타수별 데미지 배율, 사거리, 범위 각도, 넉백, 이동 감속을 바꿉니다.

## 모션 원본
`blockbench/steve_swordsman.bbmodel` — Blockbench 원본. 수정 후 Bedrock 애니메이션으로 내보내고 뼈 이름 `root`를 `body`로 바꿔
`src/main/resources/assets/combat_motion/player_animations/sword_combo.json`에 넣습니다.
타격 시점이 바뀌면 `ComboMoves.java`의 틱 값도 함께 맞춥니다.

## 빌드
GitHub에 올리면 Actions가 빌드하고, 실행 결과 화면의 Artifacts에서 jar를 받습니다.
