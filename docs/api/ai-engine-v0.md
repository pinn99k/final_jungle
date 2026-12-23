# AI 엔진이 보내는 이벤트 v0

상태: 초안

형식의 정본은 [앱 간 연동 계약 v0](event-contract-v0.md)의 3장이다. 이 문서는 엔진이 그 형식을 채우는 방법과 백엔드 테스트에 쓸 파일을 적는다.

**지금은 `ANALYSIS_GAP`만 나간다.** `STT_JUDGMENT_RESULT`는 규칙 판정을 잇는 다음 PR부터 나간다. 엔진을 모의(`ENGINE_MODE=mock`)로 켜면 `stream:analysis:results:mock`으로만 보낸다. 음성을 보내는 형식은 [음성 연결 v0](ai-engine-audio-v0.md)에 있다.

- 스키마(JSON Schema 2020-12): [envelope](ai-engine-v0/envelope.schema.json), [stt-judgment-result](ai-engine-v0/stt-judgment-result.schema.json), [analysis-gap](ai-engine-v0/analysis-gap.schema.json)
- 예시(모두 지어낸 문장): [스트림 항목 하나](ai-engine-v0/examples/envelope.json), [규칙에 걸림](ai-engine-v0/examples/stt-judgment-result-rule.json), [운영자에게만 보낼 경고](ai-engine-v0/examples/stt-judgment-result-review-required.json), [소리가 오지 않음](ai-engine-v0/examples/analysis-gap-audio-lost.json), [받아쓰기가 끊김](ai-engine-v0/examples/analysis-gap-stt-disconnected.json)

## 받을 때 알아 둘 것

- **같은 항목이 두 번 올 수 있다.** Redis가 받았는데 엔진이 답을 못 받으면 다시 보낸다. `eventId`와 `payload`는 같고 `timestamp`만 다르다.
- **`eventId`는 UUID이고, 같은 방송·세션·발언·단계면 다시 만들어도 같다.** 엔진이 다시 켜져도 중복을 거를 수 있다. 검사하지 못한 구간은 방송·세션·시작 시각·이유로 만든다.
- **`timestamp`는 스트림에 보낸 시각이다.** Redis가 멈췄다가 돌아오면 발언보다 많이 늦을 수 있다.
- **위반 후보와 검사하지 못한 구간만 보낸다.** "문제없음", "판정 못 함", 엔진 상태는 계약에 값이 없어 보내지 않는다. 그래서 이벤트가 없다는 것만으로 "문제없음"인지 "엔진이 꺼짐"인지 알 수 없다.
- `utteranceId`는 `utt-{방송 ID}-{밀리초}`다. 밀리초는 방송의 첫 소리부터 발언 시작까지이며 1씩 늘지 않는다.
- 확인하지 못한 근거 조항은 `lawRef`를 빈 글로 보낸다.

## Redis가 멈췄을 때

엔진은 이벤트를 1,000개까지 모아 두고 1초마다 다시 보낸다. 넘으면 오래된 것부터 버리고 로그에 개수를 남긴다. 그때 서버를 끄면 못 보낸 이벤트는 사라진다. 모아 둔 수와 버린 수는 `/stt-health`의 `queued`, `dropped`에 있다.

형식이 틀려 늘 실패할 이벤트는 다시 보내지 않고 버린다. 다른 이벤트는 막히지 않고, 버린 수는 `dropped`에, 방송 ID와 틀린 필드는 로그에 남는다.

## 형식을 바꿀 때

계약을 먼저 고치고 [events.py](../../ai-engine/app/events.py)를 맞춘다. `ai-engine/`에서 `python -m app.events`로 스키마를 다시 만들고 예시를 고친다. 어긋나면 `ai-engine/tests/test_events.py`가 실패한다.
