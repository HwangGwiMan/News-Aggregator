<!-- PR 제목은 Conventional Commits 형식(`종류: 설명`, 설명은 한글). Squash merge라 제목이 곧 main의 커밋 메시지가 된다 -->

## 요약
<!-- 무엇을, 왜 바꿨는지 한두 줄 -->

## 변경 내용
<!-- 핵심 결정과 그 이유 위주로 -->

## 테스트
<!-- 추가·수정한 테스트, 확인한 방법 -->

## 확인
- [ ] 최신 `main`으로 rebase하고 빌드·테스트 통과 (백엔드 `./gradlew build`, 프론트엔드 `npm run test:unit`·`npm run build` 등 해당하는 것)
- [ ] `docs/worklog.md`의 해당 영역 표에 한 줄 추가 (새로 배운 점이 있으면 "배운 점"에도)
- [ ] 해결하는 이슈가 있으면 `Closes #번호`
- [ ] 규칙·결정이 바뀌었으면 `CLAUDE.md`(백엔드) 또는 `frontend/CLAUDE.md`(프론트엔드)에 반영
