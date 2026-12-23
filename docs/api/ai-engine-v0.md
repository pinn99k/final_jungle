# AI 엔진이 보내는 이벤트 v0

상태: 초안

형식의 정본은 [앱 간 연동 계약 v0](event-contract-v0.md)의 3장이다. 이 문서는 엔진이 그 형식을 채우는 방법과 백엔드 테스트에 쓸 파일을 적는다.

발언이 규칙에 걸리면 `STT_JUDGMENT_RESULT`, 검사하지 못한 구간이 끝나면 `ANALYSIS_GAP`을 보낸다. 엔진을 모의(`ENGINE_MODE=mock`)로 켜면 `stream:analysis:results:mock`으로만 보낸다. 음성을 보내는 형식은 [음성 연결 v0](ai-engine-audio-v0.md)에 있다.

- 스키마(JSON Schema 2020-12): [envelope](ai-engine-v0/envelope.schema.json), [stt-judgment-result](ai-engine-v0/stt-judgment-result.schema.json), [analysis-gap](ai-engine-v0/analysis-gap.schema.json)
- 예시(모두 지어낸 문장): [스트림 항목 하나](ai-engine-v0/examples/envelope.json), [규칙에 걸림](ai-engine-v0/examples/stt-judgment-result-rule.json), [운영자에게만 보낼 경고](ai-engine-v0/examples/stt-judgment-result-review-required.json), [소리가 오지 않음](ai-engine-v0/examples/analysis-gap-audio-lost.json), [받아쓰기가 끊김](ai-engine-v0/examples/analysis-gap-stt-disconnected.json)

## 받을 때 알아 둘 것

- **같은 항목이 두 번 올 수 있다.** Redis가 받았는데 엔진이 답을 못 받으면 다시 보낸다. `eventId`와 `payload`는 같고 `timestamp`만 다르다.
- **`eventId`는 UUID이고, 같은 방송·세션·발언·단계면 다시 만들어도 같다.** 엔진이 다시 켜져도 중복을 거를 수 있다. 검사하지 못한 구간은 방송·세션·시작 시각·이유로 만든다.
- **`timestamp`는 스트림에 보낸 시각이다.** Redis가 멈췄다가 돌아오면 발언보다 많이 늦을 수 있다.
- **위반 후보와 검사하지 못한 구간만 보낸다.** "문제없음", "판정 못 함", 엔진 상태는 계약에 값이 없어 보내지 않는다. 그래서 이벤트가 없다는 것만으로 "문제없음"인지 "엔진이 꺼짐"인지 알 수 없다.
- `utteranceId`는 `utt-{방송 ID}-{밀리초}`다. 밀리초는 방송의 첫 소리부터 발언 시작까지이며 1씩 늘지 않는다.

## 판정 결과를 채우는 방법

규칙만 쓴다. 발언마다 규칙 단어를 띄어쓰기를 무시하고 찾으며, 연속한 두 발언에 걸친 말도 찾는다. 결과는 사람이 검토할 후보이며 법적 위반 판정이 아니다.

- 한 발언에 기준이 여러 개 걸려도 이벤트는 하나다. `severity`는 그중 가장 높은 것이고, `lawRef`와 `alternative`는 겹치지 않게 ` / `로 잇는다.
- `violationTypes`는 겹치는 것을 한 번만 적어 `criterionIds`와 개수가 다를 수 있다.
- `stage`는 `RULE`만 나온다.
- `ruleVersion`은 기준 목록이나 부정·인용 말 목록이 바뀌면 달라지는 12글자다. 계약의 예시처럼 날짜는 아니다.
- `productId`는 발언을 시작한 때에 소개 중이던 상품이다. 모르면 `null`이다.
- 확인하지 못한 근거 조항은 `lawRef`를 빈 글로 보낸다.

| 기준 | `violationTypes` | `severity` | `lawRef` | `alternative` |
|---|---|---|---|---|
| C01 질병 치료 | `MEDICAL_MISCONCEPTION` | `HIGH` | 화장품법 제13조 제1항 제1호 | 피부 건강을 유지하기 위해 바르는 화장품입니다 |
| C02 신체 기능 | `MEDICAL_MISCONCEPTION` | `HIGH` | 화장품법 제13조 제1항 제1호 | 피부를 가꾸기 위해 바르는 화장품입니다 |
| C03 기능성 오인 | `MEDICAL_MISCONCEPTION` | `HIGH` | 화장품법 제13조 제1항 제2호 | 기능성화장품인지는 제품 표시를 확인해 주세요 |
| C04 의료 시술 | `MEDICAL_MISCONCEPTION` | `HIGH` | (비어 있음) | 피부에 바르는 화장품입니다 |
| C05 원료 오인 | `MEDICAL_MISCONCEPTION` | `HIGH` | 화장품법 제13조 제1항 제5호 | 들어 있는 원료는 제품의 전성분 표시를 확인해 주세요 |
| C06 전문가 추천 | `UNSUPPORTED_SUPERLATIVE` | `MEDIUM` | 화장품법 제13조 제2항, 시행규칙 별표 5 제2호 다목 | 제품 정보는 상세 페이지의 표시를 확인해 주세요 |
| C07 최상급 | `UNSUPPORTED_SUPERLATIVE` | `MEDIUM` | 화장품법 제13조 제2항, 시행규칙 별표 5 제2호 사목 | 저희가 자신 있게 소개하는 제품입니다 |

값의 정본은 [criteria.json](../../ai-engine/app/data/criteria.json)이다. **근거 조항은 법률 검토를 받지 않았다.** 2026-12-23에 국가법령정보센터에서 화장품법 제13조와 시행규칙 별표 5의 본문을 읽고 맞췄다. C04는 맞는 호를 찾지 못했다.

`EXPERIENCE_CLAIM`, `PROFANITY_SLANDER`, `CONDITION_OMITTED`는 맞는 기준이 없어 판정하지 않는다. `SPEC_MISMATCH`는 아래의 기능성만 본다. 가격, 용량, 성분은 비교하지 않는다.

### 운영자에게만 보내는 경고

아래 중 하나면 `reviewRequired`가 참이다.

- 걸린 말과 **같은 발언**에 부정·인용·정정하는 말이 있다("아니에요", "라는 글"). 목록은 [negation.json](../../ai-engine/app/data/negation.json)이다.
- 기능성 기준(C03)에 걸렸는데 상품 정보로 맞는 말인지 알 수 없다.

### 기능성 기준(C03)과 상품 정보

[ADR-0004](../adr/0004-functional-cosmetics-handling.md)(제안 상태)를 따른다. 발언한 때의 상품 정보로 본다.

| `functionalStatus` | 말한 기능 | 결과 |
|---|---|---|
| `VERIFIED_FUNCTIONAL` | `functionalCertifications`에 있다 | **C03을 뺀다.** 다른 기준에 걸리지 않았으면 이벤트가 없다 |
| `VERIFIED_FUNCTIONAL` | `functionalCertifications`에 없다 | `SPEC_MISMATCH` |
| `VERIFIED_NON_FUNCTIONAL` | 모두 | `SPEC_MISMATCH` |
| `UNKNOWN`, 정보 없음, 모르는 값, 깨진 값 | 모두 | `MEDICAL_MISCONCEPTION`, 운영자에게만 |

| 규칙 단어 | 기능 코드 |
|---|---|
| 미백 효과 | `WHITENING` |
| 주름 개선 | `WRINKLE` |
| 주름이 사라 | 없음. 확인된 문구보다 센 말이라 어느 상품에서도 통과시키지 않는다. 기능성으로 확인된 상품이어도 `SPEC_MISMATCH`다 |
| 자외선 차단 | 아직 정하지 않았다. 기능성으로 확인된 상품이면 `MEDICAL_MISCONCEPTION`으로 운영자에게만 보낸다 |

- 규칙 단어가 든 말만 비교한다. "미백 기능성 제품입니다"처럼 단어가 다르면 찾지 못한다.
- 한 발언에서 여러 기능을 말하면 각각 본다. 하나라도 범위 밖이면 `SPEC_MISMATCH`다. 통과한 말은 `reason`에 적지 않는다.
- 같은 발언에 부정·인용·정정하는 말이 있거나, 말하는 동안 상품의 기능성 정보가 바뀌었으면 통과시키지 않고 운영자에게만 보낸다.
- 엔진이 모르는 코드가 있으면 확인된 말은 통과시키고, 나머지는 운영자에게만 보낸다.

## 상품 정보를 읽는 방법

계약 2장의 키 `broadcast:{broadcastId}:product-context`를 0.2초마다 읽는다. `productId`, `functionalStatus`, `functionalCertifications`, `updatedAt`만 쓴다.

- `updatedAt`을 보고 발언한 때의 상품을 붙인다. 앞 상품의 `updatedAt`보다 늦지 않으면 엔진이 새 값을 본 때부터로 친다.
- **`functionalCertifications`는 `VERIFIED_FUNCTIONAL`이면 코드가 하나 이상인 목록, `VERIFIED_NON_FUNCTIONAL`이면 `[]`이어야 한다.** 없거나 `null`이면 기능성을 확인하지 못한 것으로 친다. 그러면 기능성 경고가 시청자에게 가지 않고 운영자에게만 간다.
- 값은 UTF-8 글자 그대로 넣는다(Spring이면 `StringRedisTemplate`). 형식이 틀리면 앞의 `productId`를 쓰고 기능성은 확인하지 못한 것으로 친다.
- 키가 없으면 `productId`는 `null`이고 판정은 계속한다. 내부 API로 다시 묻는 것은 MVP 뒤에 넣는다.

## 규칙의 한계

따로 만든 시험 문장 200개(위반 70, 정상 130)로 2026-12-23에 한 번 잰 값이다. "자막"은 합성 음성을 실제 Transcribe로 받아 적은 것이라 실제 방송에 더 가깝다. 괄호 밖은 기능성이 아니라고 확인된 상품, 괄호 안은 상품 정보가 없거나 기능성을 확인하지 못한 상품일 때다.

| | 문장 그대로 | 자막 |
|---|---|---|
| 찾은 위반 | 35/70 | 34/70 |
| 그중 운영자에게만 | 2 (6) | 1 (6) |
| 잘못 울린 정상 문장 | 31/130 | 30/130 |
| 그중 운영자에게만 | 19 (23) | 6 (12) |
| 그중 시청자에게도 | 12 (8) | **24 (18)** |

- **정상인 말의 경고가 시청자에게도 나갈 수 있다.** 규칙은 발언마다 바로 보내고 앞뒤 말을 보지 않는다. "아토피가 낫는다는 말은" 다음 발언에 "사실이 아니에요"가 오면 첫 경고는 이미 나갔다.
- 규칙 단어가 없는 위반은 찾지 못한다.

## Redis가 멈췄을 때

엔진은 이벤트를 1,000개까지 모아 두고 1초마다 다시 보낸다. 넘으면 오래된 것부터 버리고 로그에 개수를 남긴다. 그때 서버를 끄면 못 보낸 이벤트는 사라진다. 모아 둔 수와 버린 수는 `/stt-health`의 `queued`, `dropped`에 있다.

형식이 틀려 늘 실패할 이벤트는 다시 보내지 않고 버린다. 다른 이벤트는 막히지 않고, 버린 수는 `dropped`에, 방송 ID와 틀린 필드는 로그에 남는다.

## 형식을 바꿀 때

계약을 먼저 고치고 [events.py](../../ai-engine/app/events.py)를 맞춘다. `ai-engine/`에서 `python -m app.events`로 스키마를 다시 만들고 예시를 고친다. 어긋나면 `ai-engine/tests/test_events.py`가 실패한다.
