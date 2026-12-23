# api

상태: 초안

앱 사이 계약(엔드포인트, 이벤트 형식, STOMP 토픽)의 정본을 둔다. 구현 전에 PR로 먼저 올려 합의하고, API·이벤트가 바뀌면 같은 PR에서 이 폴더를 함께 고친다.

## 문서 목록
- [앱 간 연동 계약 v0 (초안)](event-contract-v0.md) — 단일 도메인 경로, Redis 상품 스냅샷, Redis Streams 판정/채팅 이벤트, STOMP 토픽·권한, 공통 REST 응답 및 `RESYNC_REQUIRED` 규약 (`#59 T18`)
- [방송 기본 API](broadcasts.md)
- [AI 엔진이 보내는 이벤트 v0 (초안)](ai-engine-v0.md) — 계약 3장을 엔진이 채우는 방법, JSON 스키마와 예시 (`#102`)

## 변경 규칙
- **새 필드 추가 (`Additive Change`):** 기존 수신 코드가 모르는 필드를 무시하는 전제로 자유롭게 추가한다.
- **기존 필드명·타입 변경 (`Breaking Change`):** 이 문서와 영향받는 앱 코드를 같은 PR에서 수정하고 해당 담당자 리뷰를 받는다.
