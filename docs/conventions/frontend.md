# 프론트 스펙

상태: 초안 (이슈 [#66](https://github.com/pinn99k/final_jungle/issues/66) · 팀 승인 대기)

화면을 나눠 만들 때 서로 다르게 하면 안 되는 것만 적는다. 라이브러리를 고른 이유는 [ADR-0014](../adr/0014-frontend-libraries.md)에 있다.

## 목차
1. [도구](#1-도구)
2. [화면과 주소](#2-화면과-주소)
3. [데이터 규칙](#3-데이터-규칙)
4. [화면 틀과 모양](#4-화면-틀과-모양)
5. [폴더](#5-폴더)
6. [분담 (제안)](#6-분담-제안)
7. [남은 결정](#7-남은-결정)

## 1. 도구
| 역할 | 도구 |
|---|---|
| 화면 | React · TypeScript · Vite ([ADR-0005](../adr/0005-tech-stack-and-repo-layout.md)) |
| 모양 | Tailwind |
| 주소 이동 | React Router |
| 요청해서 받는 데이터 | TanStack Query |
| 서버가 밀어 주는 데이터 | stompjs로 받아 Zustand에 저장 |
| 모달 · 바텀시트 | Radix |
| 아이콘 | lucide-react |
| 송출 · 재생 | IVS Web Broadcast SDK · IVS Player SDK ([ADR-0006](../adr/0006-streaming-architecture.md)) |

stompjs와 IVS SDK는 실제로 쓰는 PR에서 설치한다.

## 2. 화면과 주소
12/30까지 만드는 화면은 8개다. 시간이 모자라면 `/admin/live`부터 뺀다. 상품과 방송은 미리 넣어 둔 데이터로 시작하고, 기업·외주 마켓 화면은 1월에 만든다.

| 주소 | 화면 | 틀 | 들어올 수 있는 사람 | 모바일 |
|---|---|---|---|---|
| `/` | 홈 | 쇼핑 | 모두 | 반응형 |
| `/login` | 로그인 | 쇼핑 | 모두 | 반응형 |
| `/products` | 상품 목록 · 검색 결과 (1월) | 쇼핑 | 모두 | 반응형 |
| `/products/:id` | 상품 상세 · 바로 구매 | 쇼핑 | 모두 (구매는 `BUYER`) | 반응형 |
| `/orders` | 내 주문 목록 | 쇼핑 | 로그인한 본인 | 반응형 |
| `/orders/:id` | 주문 상세 · 정정 기록 | 쇼핑 | 주문한 본인 | 반응형 |
| `/live/:id` | 시청 · 채팅 · 구매 · 주의/정정 | 라이브 | **모두** (채팅 쓰기·구매는 로그인) | **필수** |
| `/studio/:id` | 송출 · 경고 | 라이브 | 그 방송의 `SHOWHOST` | 반응형 |
| `/admin/live` | 방송 관제 | 라이브 | `ADMIN` | 반응형 |
| `/console/host/requests` | 의뢰 마켓 (1월) | 콘솔 | `SHOWHOST` | 반응형 |
| `/console/host/requests/:id` | 의뢰 상세와 지원 (1월) | 콘솔 | `SHOWHOST` | 반응형 |
| `/console/host/broadcasts` | 내 방송 (1월) | 콘솔 | `SHOWHOST` | 반응형 |
| `/console/company/products` | 상품 관리 (1월) | 콘솔 | `COMPANY` | 반응형 |
| `/console/company/products/new` | 상품 등록 (1월) | 콘솔 | `COMPANY` | 반응형 |
| `/console/company/requests` | 방송 의뢰 목록 (1월) | 콘솔 | `COMPANY` | 반응형 |
| `/console/company/requests/new` | 방송 의뢰 등록 (1월) | 콘솔 | `COMPANY` | 반응형 |
| `/console/company/requests/:id` | 지원자 선정 (1월) | 콘솔 | `COMPANY` | 반응형 |
| `/console/company/deals` | 한정 딜 (1월) | 콘솔 | `COMPANY` | 반응형 |

- 콘솔 주소는 제안이다. `/console/host` 아래는 쇼호스트, `/console/company` 아래는 기업이 쓴다. `/console`은 로그인이 생기기 전까지 역할을 고르는 화면이다.
- 비회원도 방송 시청과 채팅 읽기를 할 수 있다. QR로 바로 들어오게 하기 위해서다.
- 화면에서 막는 것은 안내일 뿐이다. 실제 권한은 서버가 확인한다 ([ADR-0008](../adr/0008-session-cookie-auth.md)).
- 모든 화면은 좁은 폭에서도 깨지지 않게 만든다(반응형). 휴대폰에서 끝까지 다듬는 화면은 `/live/:id` 하나다 ([ADR-0015](../adr/0015-mobile-scope.md)).

## 3. 데이터 규칙
- **요청해서 받은 것은 TanStack Query, 밀려온 것은 Zustand에 둔다.** 같은 값을 양쪽에 두지 않는다.
- 서버 호출은 `src/api/`의 함수로만 한다 ([R1](code.md)).
- 주문처럼 값을 바꾸는 요청은 자동으로 재시도하지 않고 `Idempotency-Key`를 보낸다. 성공하면 관련 조회를 다시 받게 한다(`invalidateQueries`).
- 채팅은 최근 200개만 화면에 둔다.
- 실시간 연결이 끊겼다 돌아오면 놓친 것을 REST로 다시 받고, 이벤트 ID로 중복을 거른다 ([ADR-0010](../adr/0010-realtime-chat-fanout.md)). 연결만 돌아온다고 놓친 안내가 다시 오지는 않는다.
- 주소와 이벤트 형식의 정본은 [docs/api/](../api/README.md)다. 여기에 옮겨 적지 않는다.

## 4. 화면 틀과 모양
| 틀 | 크기 | lg(1024) 미만 |
|---|---|---|
| 쇼핑 | 상단 바 64, 본문 최대 1200 | 상단 바 56 |
| 콘솔 | 사이드바 240, 본문 최대 1600 | 서랍 메뉴 |
| 라이브 | 상단 바 64, 영상 + 오른쪽 패널 360 | 영상 → 안내 → 구매 → 채팅 순서로 세로 |

- 색과 글꼴은 `src/index.css`에 등록한 토큰만 쓴다. 값은 피그마 변수와 같다. 화면 코드에 `#1b6a6d` 같은 색을 직접 쓰지 않는다.
- 간격은 4의 배수로 하고 부모의 `gap`과 `padding`으로 준다.
- 모서리는 0, 배지만 2, 프로필 사진만 원형이다.
- 쇼핑은 밝게, 라이브 틀은 어둡게 한다.
- 클래스 이름을 `bg-${color}`처럼 조립하지 않는다. Tailwind가 찾지 못해 색이 나오지 않는다.
- 터치 영역은 44px 이상으로 한다.

## 5. 폴더
```text
frontend/src/
├── api/         # 서버 호출 함수
├── components/  # 여러 화면이 같이 쓰는 부품
├── layouts/     # 화면 틀 3개
├── live/        # 실시간 연결과 저장소
├── pages/       # 주소 하나당 파일 하나
└── router.tsx   # 주소 목록
```

## 6. 분담 (제안)
팀 동의를 받으면 확정한다.

| 담당 | 범위 |
|---|---|
| 민구 | 뼈대, 공용 부품, 홈, 로그인, 경고·정정 표시, 관제 |
| 민기 | 상품, 주문 |
| 국환 | 송출, 영상 플레이어 |
| 우진 | 채팅 |

## 7. 남은 결정
- 실시간 주소와 이벤트 형식: [#59 (T18)](https://github.com/pinn99k/final_jungle/issues/59)
- 정정 안내를 재생 시점에 맞추는 방법: [#45 (T04)](https://github.com/pinn99k/final_jungle/issues/45)
