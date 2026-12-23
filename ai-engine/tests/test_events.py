"""이벤트가 앱 간 연동 계약 v0(docs/api/event-contract-v0.md)와 같은지 본다."""

import datetime as dt
import json
import re
import unittest
from pathlib import Path
from typing import Any

from pydantic import ValidationError

from app import events

DOCS = Path(__file__).resolve().parents[2] / "docs/api"
CONTRACT = (DOCS / "event-contract-v0.md").read_text("utf-8")
EXAMPLES = {
    p.stem: json.loads(p.read_text("utf-8"))
    for p in sorted((events.SCHEMAS / "examples").glob("*.json"))
}
MODELS = {
    "envelope": events.Envelope,
    "stt-judgment-result": events.Judgment,
    "analysis-gap": events.AnalysisGap,
}
# 계약 3.3의 예시를 문서에서 그대로 읽는다. 계약이 바뀌면 여기서 걸린다
RESULT = json.loads(re.findall(r"### 3\.3 .*?```json\n(.*?)```", CONTRACT, re.S)[0])
GAP = {
    "broadcastSessionId": "sess-42-01",
    "gapStartedAt": "2026-12-22T04:30:05.120Z",
    "gapEndedAt": "2026-12-22T04:30:09.120Z",
    "reason": "STT_DISCONNECTED",
}


def accepts(name: str, payload: dict[str, Any]) -> bool:
    model = next(m for kind, m in MODELS.items() if name.startswith(kind))
    try:
        model.model_validate_json(json.dumps(payload))
    except ValidationError:
        return False
    return True


class Contract(unittest.TestCase):
    def test_same_as_the_contract_document(self) -> None:
        self.assertEqual(list(events.Judgment.model_fields), list(RESULT))
        self.assertTrue(accepts("stt-judgment-result", RESULT))
        self.assertTrue(accepts("analysis-gap", GAP))
        gap = re.findall(r"### 3\.5 .*?`(\{.*?\})`", CONTRACT, re.S)[0]
        self.assertEqual(list(events.AnalysisGap.model_fields), re.findall(r'"(\w+)":', gap))
        table = re.findall(r"### 3\.2 .*?(?=### 3\.3)", CONTRACT, re.S)[0]
        self.assertEqual(
            list(events.Envelope.model_fields), re.findall(r"^\| `(\w+)` \|", table, re.M)
        )
        self.assertIn(f"`{events.STREAM}`", CONTRACT)
        self.assertIn(f"`MAXLEN ~ {events.MAXLEN}`", CONTRACT)
        kinds = re.findall(r"`violationTypes` \(6종.*", CONTRACT)[0]
        for kind in re.findall(r"`([A-Z_]+)`", kinds):
            self.assertTrue(accepts("stt-judgment-result", RESULT | {"violationTypes": [kind]}))

    def test_schema_files_are_current(self) -> None:
        made = events.schemas()
        for name, text in made.items():
            self.assertEqual(
                (events.SCHEMAS / name).read_text("utf-8"),
                text,
                "python -m app.events로 다시 만든다",
            )
        self.assertEqual({p.name for p in events.SCHEMAS.glob("*.json")}, set(made))

    def test_examples_pass(self) -> None:
        self.assertEqual(len(EXAMPLES), 5)
        for name, payload in EXAMPLES.items():
            self.assertTrue(accepts(name, payload), name)
        e = EXAMPLES["envelope"]
        result = events.Judgment.model_validate_json(e["payload"])
        self.assertEqual(result.model_dump(), EXAMPLES["stt-judgment-result-rule"])
        self.assertEqual(events.judgment_event(e["broadcastId"], result).id, e["eventId"])

    def test_wrong_payloads_are_rejected(self) -> None:
        rule, gap = "stt-judgment-result-rule", "analysis-gap-audio-lost"
        for name, change in (
            (rule, {"spokenAt": "2027-01-05T20:00:00+09:00"}),
            (rule, {"spokenAt": "2027-01-05T11:00:00Z"}),
            (rule, {"extra": 1}),
            (rule, {"utteranceId": "utt-42"}),
            (rule, {"productId": "101"}),
            (rule, {"stage": "LLM"}),
            (rule, {"criterionIds": []}),
            (rule, {"violationTypes": ["EFFICACY"]}),
            (rule, {"severity": "높음"}),
            (rule, {"reviewRequired": 1}),
            (gap, {"reason": "LIMIT"}),
            (gap, {"gapEndedAt": EXAMPLES[gap]["gapStartedAt"]}),
            (gap, {"gapEndedAt": "2027-02-30T11:00:00.000Z"}),
            ("envelope", {"eventType": "ENGINE_STATUS"}),
            ("envelope", {"broadcastId": 42}),
            ("envelope", {"eventId": "s1:1:RULE"}),
        ):
            self.assertFalse(accepts(name, EXAMPLES[name] | change), (name, change))
        for name, payload in EXAMPLES.items():
            for key in payload:
                less = {k: v for k, v in payload.items() if k != key}
                self.assertFalse(accepts(name, less), (name, key))


class Build(unittest.TestCase):
    def test_time_is_utc_milliseconds(self) -> None:
        kst = dt.timezone(dt.timedelta(hours=9))
        self.assertEqual(
            events.utc(dt.datetime(2027, 1, 5, 20, 0, 1, 234567, kst)), "2027-01-05T11:00:01.234Z"
        )
        with self.assertRaises(ValueError):
            events.utc(dt.datetime(2027, 1, 5))

    def test_event_ids(self) -> None:
        """같은 방송, 세션, 발언, 단계면 같고 하나라도 다르면 다르다."""
        base = events.Judgment(**RESULT)
        seen = [events.judgment_event("42", base).id, events.judgment_event("43", base).id]
        for change in (
            {"broadcastSessionId": "x"},
            {"utteranceId": "utt-42-1"},
            {"stage": "LLM_RAG"},
        ):
            seen.append(events.judgment_event("42", base.model_copy(update=change)).id)
        self.assertEqual(len(set(seen)), 5)
        later = base.model_copy(update={"judgedAt": "2026-12-22T04:31:05.520Z"})
        self.assertEqual(events.judgment_event("42", later).id, seen[0])
        # 값이 바뀌면 이미 나간 이벤트와 같은 것인지 알 수 없게 된다
        self.assertEqual(seen[0], "32a0915d-90ff-5540-b769-88468bec5f7a")

    def test_stream_entry_keeps_the_id_and_the_payload(self) -> None:
        event = events.gap_event("42", events.AnalysisGap(**GAP))
        one, two = events.entry(event), events.entry(event)
        self.assertEqual((one["eventId"], one["payload"]), (two["eventId"], two["payload"]))
        self.assertEqual((one["eventType"], one["broadcastId"]), ("ANALYSIS_GAP", "42"))
        self.assertEqual(json.loads(one["payload"]), GAP)


if __name__ == "__main__":
    unittest.main()
