# AI 엔진 (T05 · T06)

상태: 초안

2026년 12월 23일 기준 · 도영 담당 T05·T06의 구현과 측정 현황. 서버가 음성을 받아 글자로 바꾸지만 판정은 아직 잇지 않았다.

| 안건 | 상태 | `ai-engine/app/`의 코드 |
|---|---|---|
| **T05** STT·청킹 | 측정을 마치고 결정이 확정됨 ([ADR-0012](../docs/adr/0012-stt-and-chunking-strategy.md)) | `broadcast.py`, `transcribe.py`, `usage.py` |
| **T06** 3단계 판정·라우팅 | **진행 중.** 1단계 규칙과 3단계 LLM 호출·검증만 구현. 라우팅 기준은 정하지 않음 | `judge.py`, `model_client.py`, `data/criteria.json` |

## 실행

Python 3.12를 쓴다. 패키지 버전은 `requirements.txt`에서만 고친다. `ai-engine/`에서:

```sh
pip install -r requirements.txt
python -m app.main                       # 헬스: http://localhost:8000/stt-health
python -m unittest discover -s tests     # Redis가 없어도 된다
```

읽는 환경변수는 `AI_ENGINE_PORT`(기본 8000), `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED`(`true`/`false`)와 아래 네 가지다. 모두 비어 있어도 서버는 켜지고, Redis가 없으면 음성 연결을 거절한다.

- `ENGINE_MODE`: `mock`이면 AWS를 부르지 않고 지어낸 자막을 쓴다. 기본은 `real`이고 **Transcribe 요금이 나간다.**
- `USAGE_DIR`: 하루 사용 금액을 적는 폴더. 컨테이너는 `/data`, 그 밖은 사용자 폴더의 `.tcomuse`다.
- `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`: 있으면 가장 먼저 쓴다.
- `AWS_PROFILE`: 있으면 AWS CLI에 묻는다. 둘 다 없으면 EC2 서버에 붙은 권한을 쓴다.

## 구현한 것

- **서버와 결과 전송:** 헬스체크를 하고, 판정 결과와 검사하지 못한 구간을 [앱 간 연동 계약](../docs/api/event-contract-v0.md) 형식으로 Redis Streams에 보내는 코드가 있다. Redis가 멈추면 1,000개까지 모아 두었다가 순서대로 보낸다([보내는 방법](../docs/api/ai-engine-v0.md)). 지금은 검사하지 못한 구간만 나간다.
- **음성 수신:** `/stt-ws`로 1회용 티켓을 확인하고 음성을 받는다([형식](../docs/api/ai-engine-audio-v0.md)). 완성된 발언은 번호, 말이 끝난 시각, 글자 수만 로그에 적는다.
- **음성 인식:** Transcribe에 연결해 자막 줄을 만든다. 끊기면 다시 연결하고, 자막이 빠진 구간을 남긴다.
- **금액 한도:** 보낸 음성 길이로 AWS 금액을 추정하고, 정한 하루 한도에 닿으면 멈춘다.
- **1단계 규칙:** 7개 기준의 단어를 띄어쓰기를 무시하고 찾는다. 단, "공인"과 "고기능성"은 띄어 쓴 말의 첫 글자에서 시작할 때만 걸린다. 연속한 두 줄에 걸친 표현도 찾는다.
- **3단계 LLM:** 발언 하나를 보내고 JSON 응답을 검증한다. 형식이 틀리거나 목록에 없는 기준을 답하면 무효로 처리한다. 지금은 실험용으로 Ollama만 연결할 수 있다.

## 아직 없는 것

- **판정 연결:** 규칙 판정을 서버에 잇지 않았다. 그래서 판정 결과 이벤트는 아직 나가지 않는다.
- **배포 서버 확인:** EC2에 붙은 권한으로 Transcribe에 연결되는지 아직 보지 못했다([필요한 권한](../infra/README.md#3-iam-설정-ec2-instance-profile--github-actions-oidc)).
- **T06 라우팅:** 2단계 경량 분류기, 의심도 기준 점수, 도입 전후의 호출 절감·오탐·미탐 비교, 규정 검색(RAG)이 모두 없다.
- **위반 유형 4종:** 아래 표에서 기준이 "없음"인 2, 4, 5, 6번은 아직 판정하지 않는다.

## 위반 유형

코드의 7개 기준은 식약처 금지 표현 범주에서 만든 실험용이고, 규칙 단어는 법률 검토를 받지 않았다. 기준마다 유형과 심각도를 `data/criteria.json`에 적었다. 유형은 [ADR-0003](../docs/adr/0003-violation-categories.md)을, 심각도는 [기획안 3.3](../docs/product/plan.md#33-유형별-조치-등급표)의 기본 심각도를 따랐다. ADR-0003은 아직 제안 상태라 바뀌면 다시 맞춘다.

| 유형 | 영문 이름 | 우리 기준 | 심각도 |
|---|---|---|---|
| 1 의약품 오인·효능 과장 | `MEDICAL_MISCONCEPTION` | C01~C05 | `HIGH` |
| 2 체험기로 효능 단정 | `EXPERIENCE_CLAIM` | 없음 | - |
| 3 근거 없는 최상급 | `UNSUPPORTED_SUPERLATIVE` | C07, C06(임시) | `MEDIUM` |
| 4 상품 DB 불일치 | `SPEC_MISMATCH` | 없음 | - |
| 5 욕설·비방 | `PROFANITY_SLANDER` | 없음 | - |
| 6 거래 조건 누락 | `CONDITION_OMITTED` | 없음 | - |

C06(전문가 추천·공인)은 꼭 맞는 유형이 없어 3번에 임시로 넣었다.

## T06의 예비 측정

| 항목 | 결과 | 조건 |
|---|---|---|
| 발언 끝 → 규칙 경고 | 중앙값 0.4초, p95 0.7초 | 합성 음성, 경고 9건. **Whisper 자막 기준** |
| 발언 끝 → LLM 경고 | 중앙값 3.5초, p95 4.4초 | 합성 음성, 경고 17건. **Whisper 자막 기준** |
| LLM 판정 | 검토 대상 9개 모두 탐지, 정상 9개 중 1개에 잘못 경고 | 글로 넣은 시험 문장 18개 |
| LLM 호출 비율 | 자막 96줄 중 96줄 | 녹음 3분. 거르는 단계가 없어 모두 보냄 |

표본이 작아 T06의 결정 근거로 쓰지 않는다. 규칙은 부정문과 인용문에도 경고한다.

## 다음 작업

1. 같은 정답 문장으로 `전부 LLM`, `규칙만`, `규칙+분류기`를 비교해 라우팅 기준을 정하고 T06 ADR을 올린다.
2. 규칙 판정을 결과 전송에 연결한다. 음소거 동안 무엇을 보낼지는 T02 담당자와 정한다.
3. AI 장애 때의 전환과 복구를 정한다(T10).
