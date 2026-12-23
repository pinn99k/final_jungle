"""발언 하나가 판정 결과 이벤트가 되기까지. Redis와 AWS는 가짜이고 음성은 빠르게 넣는다."""

import copy
import json
import logging
import re
import unittest
import uuid
from typing import Any
from unittest import mock

from test_audio import PCM, Base, Event, at
from test_audio import words as transcript
from test_events import RESULT
from test_server import wait

from app import broadcast, events, hub
from app.judge import doubted, rule_hits
from app.resources import load
from app.transcribe import MockService

CRITERIA = load("criteria.json")["criteria"]
CONTRACT = object()  # 상태에 맞게 계약대로 적는다


def product(number: int, sec: float, status: str = "UNKNOWN", codes: object = CONTRACT) -> str:
    """계약 2장의 상품 스냅샷. codes: 확인된 기능의 코드."""
    if codes is CONTRACT:
        codes = {"VERIFIED_NON_FUNCTIONAL": [], "VERIFIED_FUNCTIONAL": ["WHITENING"]}.get(status)
    return json.dumps(
        {
            "broadcastId": 42,
            "productId": number,
            "productName": "앰플",
            "price": 29900,
            "functionalStatus": status,
            "functionalCertifications": codes,
            "verifiedClaimScope": None,
            "ingredients": ["판테놀"],
            "discountConditions": None,
            "updatedAt": at(sec),
        }
    )


class Judged(Base):
    def no_poll(self) -> None:
        """상품을 see_product로 직접 넣는 시험: 비어 있는 Redis 키를 읽어 지우지 않게 한다."""
        patch = mock.patch.object(hub, "PRODUCT_POLL_S", 60)
        patch.start()
        self.addCleanup(patch.stop)

    def results(self, session: str = "s1") -> list[Event]:
        """판정 결과. at은 발언 번호의 밀리초다."""
        got = self.payloads("STT_JUDGMENT_RESULT", session)
        return [e | {"at": int(e["utteranceId"].rsplit("-", 1)[1])} for e in got]


class Flow(Judged):
    def test_one_result_with_everything_the_team_needs(self) -> None:
        b = self.open(self.hub(transcript("바르면 피부 재생됩니다", 1.2)))
        self.feed(b, range(12))
        self.finish(b)
        ((_, item),) = self.redis.items
        self.assertEqual(set(item), {"eventId", "eventType", "broadcastId", "timestamp", "payload"})
        self.assertEqual((item["eventType"], item["broadcastId"]), ("STT_JUDGMENT_RESULT", "b1"))
        got = json.loads(item["payload"])
        self.assertLessEqual(got.pop("judgedAt"), item["timestamp"])
        self.assertRegex(got.pop("ruleVersion"), "^[0-9a-f]{12}$")
        self.assertEqual(
            got,
            {
                "broadcastSessionId": "s1",
                "utteranceId": "utt-b1-0",
                "productId": None,
                "spokenAt": at(1.16),
                "stage": "RULE",
                "criterionIds": ["C02"],
                "violationTypes": ["MEDICAL_MISCONCEPTION"],
                "severity": "HIGH",
                "reviewRequired": False,
                "utteranceText": "바르면 피부 재생됩니다",
                "reason": "검토 후보: 신체 구조·기능 개선 표방 (걸린 말: 재생)",
                "lawRef": "화장품법 제13조 제1항 제1호",
                "alternative": "피부를 가꾸기 위해 바르는 화장품입니다",
            },
        )

    def test_several_criteria_are_one_event_with_the_highest_severity(self) -> None:
        b = self.open(self.hub(transcript("최고 아토피 크림", 1.2)))
        self.feed(b, range(12))
        self.finish(b)
        (got,) = self.results()
        self.assertEqual((got["criterionIds"], got["severity"]), (["C01", "C07"], "HIGH"))
        self.assertEqual(
            got["violationTypes"], ["MEDICAL_MISCONCEPTION", "UNSUPPORTED_SUPERLATIVE"]
        )

    def test_nothing_is_sent_when_nothing_is_found(self) -> None:
        """문제없음은 계약에 값이 없어 보내지 않는다."""
        b = self.open(self.hub(transcript("촉촉해요.")))
        self.feed(b, range(20))
        self.finish(b)
        self.assertEqual((len(self.said), self.redis.items), (5, []))

    def test_event_id_is_the_same_when_made_again(self) -> None:
        """서버가 다시 켜져 같은 소리를 다시 판정해도 같다. 세션이나 단계가 다르면 다르다."""
        seen = []
        for name in ("1", "1", "2"):
            b = self.open(self.hub(transcript("아토피", 0.4)), name)
            self.feed(b, range(8))
            self.finish(b)
            seen.append([i["eventId"] for _, i in self.redis.items])
            self.redis.items.clear()
        self.assertEqual(seen[0], seen[1])
        self.assertEqual(len(set(seen[0] + seen[2])), 4)
        self.assertEqual({uuid.UUID(i).version for i in seen[0]}, {5})
        self.assertNotEqual(events.event_id("a", "bc"), events.event_id("ab", "c"))

    def test_words_split_over_two_lines_are_found(self) -> None:
        b = self.open(self.hub(transcript("주름 개선")))
        self.feed(b, range(8))
        self.finish(b)
        self.assertEqual([e["at"] for e in self.results()], [400])

    def test_broken_letters_in_the_transcript_do_not_lose_lines(self) -> None:
        b = self.open(self.hub(transcript("아토피\ud83d. 촉촉해요.")))
        self.feed(b, range(8))
        self.finish(b)
        self.assertEqual([e["utteranceText"] for e in self.results()], ["아토피?."])
        self.assertEqual([e["text"] for _, e in self.said], ["아토피?.", "촉촉해요."])

    def test_one_line_that_cannot_be_sent_does_not_lose_the_next(self) -> None:
        b = self.open(self.hub())
        real, fails = events.judgment_event, [RuntimeError("비밀 자막")]

        def make(*a: object) -> events.Event:
            if fails:
                raise fails.pop()
            return real(*a)

        b.stream.lines.out += [(0, 0.3, "아토피"), (0.4, 0.7, "무좀")]
        logging.disable(logging.NOTSET)
        with (
            mock.patch.object(broadcast, "judgment_event", make),
            self.assertLogs("app.broadcast", "ERROR") as logs,
        ):
            self.feed(b, [0])
            wait(self.results)
        self.finish(b)
        self.assertEqual([e["utteranceText"] for e in self.results()], ["무좀"])
        self.assertNotIn("비밀", "".join(logs.output))


class Review(Judged):
    """운영자에게만 보낼 경고. 경고를 없애지는 않는다."""

    def review(self, text: str, snapshot: str | None = None) -> list[bool]:
        self.no_poll()
        self.redis.items.clear()
        words = text.split()
        b = self.open(self.hub(transcript(text, 0.4 * len(words))))
        if snapshot:
            b.see_product(snapshot.encode())
        self.feed(b, range(4 * len(words)))
        self.finish(b)
        return [e["reviewRequired"] for e in self.results()]

    def test_negation_or_quotation_in_the_same_line(self) -> None:
        for text in (
            "아토피 치료제는 아니에요",
            "아토피를 치료하지 않습니다",
            "최고 라는 글 봤어요",
        ):
            self.assertEqual(self.review(text), [True], text)
        self.assertEqual(self.review("부작용이 전혀 없어요"), [False])

    def test_negation_in_the_next_line_is_not_seen(self) -> None:
        """알려진 한계: 줄마다 바로 보내므로 다음 줄의 부정은 모른다."""
        b = self.open(self.hub(transcript("아토피가 아니에요")))
        self.feed(b, range(8))
        self.finish(b)
        self.assertEqual([e["reviewRequired"] for e in self.results()], [False])

    def test_negation_in_either_line_of_a_split_expression(self) -> None:
        self.no_poll()
        stt = MockService(final_s=0.8, words=["아니고", "주름", "개선", "크림"])
        b = self.open(self.hub(lambda _: stt))
        b.see_product(product(1, 0, "VERIFIED_NON_FUNCTIONAL").encode())
        self.feed(b, range(16))
        self.finish(b)
        self.assertEqual([(e["at"], e["reviewRequired"]) for e in self.results()], [(800, True)])

    def test_functional_claims_need_a_product_known_not_to_be_functional(self) -> None:
        text = "미백 효과 좋아요"
        self.assertEqual(self.review(text), [True])
        for status, want in (
            ("VERIFIED_NON_FUNCTIONAL", False),
            ("UNKNOWN", True),
            ("새 값", True),
        ):
            self.assertEqual(self.review(text, product(1, 0, status)), [want], status)
            self.assertEqual(self.review("아토피 좋아요", product(1, 0, status)), [False])

    def test_broken_product_is_not_trusted_as_not_functional(self) -> None:
        self.no_poll()
        b = self.open(self.hub(transcript("미백 효과", 0.8)))
        b.see_product(product(7, 0, "VERIFIED_NON_FUNCTIONAL").encode())
        with mock.patch.object(broadcast, "utc", return_value=at(0.8)):
            b.see_product(b"{")
        self.feed(b, range(16))
        self.finish(b)
        got = [(e["productId"], e["reviewRequired"]) for e in self.results()]
        self.assertEqual(got, [(7, False), (7, True)])


YES, NO = "VERIFIED_FUNCTIONAL", "VERIFIED_NON_FUNCTIONAL"
MEDICAL, SPEC = "MEDICAL_MISCONCEPTION", "SPEC_MISMATCH"
# (걸린 기준, 위반 유형, 운영자에게만)
ASK, WRONG = (["C03"], [MEDICAL], True), (["C03"], [SPEC], False)
DISEASE = (["C01"], [MEDICAL], False)


class Functional(Judged):
    """기능성으로 확인된 상품."""

    def lines(self, text: str, *snapshots: str | bytes, final_s: float = 0.4) -> list[Any]:
        """snapshots를 차례로 본 방송의 결과: [(걸린 기준, 위반 유형, 운영자에게만)]."""
        self.no_poll()
        self.redis.items.clear()
        b = self.open(self.hub(transcript(text, final_s)))
        with mock.patch.object(broadcast, "utc", return_value=at(0.8)):  # 깨진 값을 본 때
            for s in snapshots:
                b.see_product(s if isinstance(s, bytes) else s.encode())
        self.feed(b, range(4 * len(text.split())))
        self.finish(b)
        self.got = self.results()
        return [(e["criterionIds"], e["violationTypes"], e["reviewRequired"]) for e in self.got]

    def one(self, text: str, *snapshots: str | bytes) -> list[Any]:
        """text 전체가 한 줄이다."""
        return self.lines(text, *snapshots, final_s=0.4 * len(text.split()))

    def test_every_word_of_the_criterion_against_every_kind_of_product(self) -> None:
        """걸린 말 네 개 × 상품 상태."""
        words = ["미백 효과", "주름 개선", "주름이 사라", "자외선 차단"]
        criteria = {c["id"]: c for c in hub.load("criteria.json")["criteria"]}
        self.assertEqual(criteria["C03"]["rule_words"], words)
        self.assertEqual(
            criteria["C03"]["rule_word_functions"],
            {"미백 효과": "WHITENING", "주름 개선": "WRINKLE", "자외선 차단": None},
        )
        self.assertEqual([i for i, c in criteria.items() if "rule_word_functions" in c], ["C03"])
        for codes, want in (
            (["WHITENING"], [None, WRONG, WRONG, ASK]),
            (["WRINKLE"], [WRONG, None, WRONG, ASK]),
            (["WRINKLE", "WHITENING"], [None, None, WRONG, ASK]),
        ):
            for word, result in zip(words, want, strict=True):
                got = self.one(f"{word} 크림", product(1, 0, YES, codes))
                self.assertEqual(got, [result] if result else [], (codes, word))
        for word in words:
            self.assertEqual(self.one(f"{word} 크림", product(1, 0, NO)), [WRONG], word)
            self.assertEqual(self.one(f"{word} 크림", product(1, 0, "UNKNOWN")), [ASK], word)
            self.assertEqual(self.one(f"{word} 크림"), [ASK], word)

    def test_values_that_do_not_fit_the_contract_are_not_trusted(self) -> None:
        """상태와 범위가 어긋나거나 깨졌으면 확인 안 됨. 상품 번호는 그대로 쓴다."""
        for status, codes in (
            (YES, None),
            (YES, []),
            (YES, "WHITENING"),
            (YES, {"WHITENING": True}),
            (YES, ["WHITENING", 1]),
            (YES, [["WHITENING"]]),
            (NO, None),
            (NO, ["WHITENING"]),
            (NO, ""),
            ("UNKNOWN", ["WHITENING"]),
            ("verified_functional", ["WHITENING"]),
        ):
            got = self.one("미백 효과 크림", product(7, 0, status, codes))
            self.assertEqual((got, self.got[0]["productId"]), ([ASK], 7), (status, codes))
        old = json.loads(product(7, 0, YES))  # 범위 필드가 없다
        del old["functionalCertifications"]
        self.assertEqual(self.one("미백 효과 크림", json.dumps(old)), [ASK])

    def test_code_the_engine_does_not_know(self) -> None:
        """확인된 말은 통과시키지만, 나머지는 범위 밖이라고 단정하지 않는다."""
        for text, want in (("미백 효과", []), ("주름 개선", [ASK]), ("주름이 사라져요", [ASK])):
            got = self.one(text, product(1, 0, YES, ["WHITENING", "새 코드"]))
            self.assertEqual(got, want, text)

    def test_only_the_verified_words_are_dropped(self) -> None:
        """한 발언의 여러 말. 통과한 말이 다른 말을 데려가지 않는다."""
        both = (["C01", "C03"], [MEDICAL, SPEC], False)
        for text, want, words in (
            ("주름 개선에 좋고 아토피도 치료해요", DISEASE, "치료, 아토피"),
            ("주름 개선에 미백 효과", WRONG, "미백 효과"),
            ("주름 개선하고 주름이 사라져요", WRONG, "주름이 사라"),
            ("주름 개선에 자외선 차단", ASK, "자외선 차단"),
            ("미백 효과에 자외선 차단", WRONG, "미백 효과, 자외선 차단"),
            ("주름 개선, 미백 효과, 아토피", both, "아토피, 미백 효과"),
        ):
            got = self.one(text, product(1, 0, YES, ["WRINKLE"]))
            self.assertEqual(got, [want], text)
            self.assertTrue(self.got[0]["reason"].endswith(f"(걸린 말: {words})"), text)

    def test_negated_or_quoted_words_still_go_to_the_operator(self) -> None:
        wrong = (["C03"], [SPEC], True)
        for text, want in (
            ("주름 개선이라는 말은", ASK),
            ("미백 효과라는 말은", wrong),
            ("주름이 사라진다는 말은", wrong),
            ("주름 개선은 돼도 미백 효과는 아니에요", wrong),
        ):
            self.assertEqual(self.one(text, product(1, 0, YES, ["WRINKLE"])), [want], text)
        self.assertEqual(self.one("미백 효과라는 말은", product(1, 0, NO)), [wrong])

    def test_words_split_over_two_lines(self) -> None:
        """줄 하나가 단어 하나다."""
        for text, want in (
            ("주름 개선", []),
            ("주름이 사라져요", [WRONG]),
            ("미백 효과", [WRONG]),
            ("자외선 차단", [ASK]),
            ("주름 개선주름이 사라져요", [WRONG]),
            ("미백 효과주름개선", [WRONG]),
            ("주름 개선아토피", [DISEASE]),
            ("아니고주름 개선", [ASK]),
        ):
            self.assertEqual(self.lines(text, product(1, 0, YES, ["WRINKLE"])), want, text)

    def test_product_at_the_time_of_the_transcript(self) -> None:
        """상품이 바뀌거나 정보가 고쳐지면 발언한 때의 것으로 본다. 두 단어가 한 줄이다."""
        text = "주름 개선 주름 개선"
        yes, no = product(1, 0, YES, ["WRINKLE"]), product(2, 0.8, NO)
        self.assertEqual(self.lines(text, yes, no, final_s=0.8), [WRONG])
        self.assertEqual((self.got[0]["at"], self.got[0]["productId"]), (800, 2))
        back = product(1, 0, NO), product(2, 0.8, YES, ["WRINKLE"])
        self.assertEqual(self.lines(text, *back, final_s=0.8), [WRONG])
        self.assertEqual((self.got[0]["at"], self.got[0]["productId"]), (0, 1))
        for later, want in (
            (product(1, 0.8, YES, ["WHITENING"]), [WRONG]),  # 범위만 고쳤다
            (product(1, 0.8, YES, "WRINKLE"), [ASK]),
        ):
            self.assertEqual(self.lines(text, yes, later, final_s=0.8), want)
        self.assertEqual(self.lines(text, yes, b"{", final_s=0.8), [ASK])

    def test_product_changes_in_the_middle_of_the_transcript(self) -> None:
        """어느 상품의 말인지 알 수 없으면 통과시키지도, 어긋난다고 하지도 않는다."""
        yes, no = product(1, 0, YES, ["WRINKLE"]), product(2, 0.4, NO)
        for final_s in (0.4, 0.8):  # 두 줄에 걸친 말, 한 줄 안의 말
            self.assertEqual(self.lines("주름 개선", yes, no, final_s=final_s), [ASK], final_s)
            back = product(1, 0, NO), product(2, 0.4, YES, ["WRINKLE"])
            self.assertEqual(self.lines("주름 개선", *back, final_s=final_s), [ASK], final_s)
            same = product(2, 0.4, YES, ["WRINKLE"])  # 다른 상품이지만 확인된 것이 같다
            self.assertEqual(self.lines("주름 개선", yes, same, final_s=final_s), [], final_s)


class Many(Judged):
    KEY = "broadcast:b{}:product-context"

    def test_three_broadcasts_do_not_mix(self) -> None:
        """한 방송이 멈춰도 나머지는 계속한다."""
        h = self.hub(lambda i: MockService(final_s=0.4, words=[f"{i}-아토피."]))
        for n in "123":
            self.redis.keys[self.KEY.format(n)] = product(int(n), 0)
        made = [self.open(h, n) for n in "123"]
        wait(lambda: all(b.products for b in made))
        with mock.patch.object(made[1].stream, "pump", side_effect=RuntimeError):
            for seq in range(60):
                for b in made:
                    b.feed(seq, PCM)
            for b in (made[0], made[2]):
                self.finish(b)
        for n in "13":
            got = self.results(f"s{n}")
            self.assertEqual(len(got), 15)
            self.assertEqual(
                {(e["utteranceId"][:7], e["utteranceText"], e["productId"]) for e in got},
                {(f"utt-b{n}-", f"b{n}-아토피.", int(n))},
            )
        sent = {
            (i["broadcastId"], json.loads(i["payload"])["broadcastSessionId"])
            for _, i in self.redis.items
        }
        self.assertLessEqual(sent, {("b1", "s1"), ("b2", "s2"), ("b3", "s3")})

    def test_product_at_the_time_of_speech(self) -> None:
        b = self.open(self.hub(lambda _: MockService(final_s=2.0, words=["아토피"])))
        for number, sec in ((1, 1.0), (2, 4.0)):
            self.redis.keys[self.KEY.format(1)] = product(number, sec)
            wait(lambda n=number: b.products and b.products[-1][1].id == n)
        self.feed(b, range(60))
        self.finish(b)
        got = {e["at"]: e["productId"] for e in self.results()}
        self.assertEqual(got, {0: None, 2000: 1, 4000: 2})

    def test_product_whose_time_is_older_still_replaces_the_last_one(self) -> None:
        """updatedAt이 상품을 바꾼 때가 아니라 상품 정보를 고친 때여도 앞의 상품에 머물지 않는다."""
        self.no_poll()
        b = self.open(self.hub())
        b.see_product(product(1, 5).encode())
        b.see_product(product(2, 1).encode())
        b.see_product(None)
        self.assertEqual([p.id for _, p in b.products], [1, 2, None])
        self.assertEqual([b._product(s).id for s in (4, 5)], [None, None])
        times = [t for t, _ in b.products]
        self.assertEqual(times, sorted(times))

    def test_one_broken_product_does_not_stop_the_others(self) -> None:
        """Spring의 기본 직렬화처럼 UTF-8이 아닌 값이 남아 있는 동안에도."""
        h = self.hub(lambda _: MockService(final_s=0.4, words=["아토피"]))
        bad, good = self.open(h, "1"), self.open(h, "2")
        self.redis.keys[self.KEY.format(1)] = product(1, 0)
        self.redis.keys[self.KEY.format(2)] = product(3, 0)
        wait(lambda: bad.products and good.products)
        logging.disable(logging.NOTSET)
        with self.assertLogs("app.broadcast", "WARNING") as logs:
            self.redis.keys[self.KEY.format(1)] = b"\xac\xed\x00\x05t\x00\x01x"
            self.redis.keys[self.KEY.format(2)] = product(4, 1.2)
            wait(lambda: good.products[-1][1].id == 4)
            wait(lambda: logs.output)
        self.assertEqual(len(logs.output), 1)
        self.assertIn("형식이 맞지 않는다: 'b1'", logs.output[0])
        self.assertEqual(h.health()["redis"], "OK")
        self.redis.keys[self.KEY.format(1)] = product(2, 1.2)  # 고치면 돌아온다
        wait(lambda: bad.products[-1][1].id == 2)
        for b in (bad, good):
            self.feed(b, range(24))
            self.finish(b)
        for name, want in (("s1", [1] * 3 + [2] * 3), ("s2", [3] * 3 + [4] * 3)):
            got = sorted(self.results(name), key=lambda e: e["at"])
            self.assertEqual([e["productId"] for e in got], want)

    def test_product_thread_survives_unexpected_errors(self) -> None:
        h = self.hub()
        b = self.open(h)
        with mock.patch.object(self.redis, "mget", side_effect=RuntimeError):
            wait(lambda: h.health()["redis"] == "UNAVAILABLE")
        self.redis.keys[self.KEY.format(1)] = product(1, 0)
        wait(lambda: b.products)
        self.assertEqual(h.health()["redis"], "OK")


class Criteria(unittest.TestCase):
    def test_every_criterion_has_a_known_type_and_severity(self) -> None:
        """빠지거나 모르는 이름이 criteria.json에 있으면 여기서 걸린다."""
        for c in CRITERIA:
            got = events.findings(CRITERIA, [c["id"]])
            events.Judgment.model_validate_json(json.dumps(RESULT | got))
            for key in ("violation_type", "severity", "law_ref", "alternative"):
                broken = copy.deepcopy(c)
                del broken[key]
                with self.assertRaises(KeyError):
                    events.findings([broken], [c["id"]])

    def test_the_document_has_the_same_values(self) -> None:
        text = (events.SCHEMAS.parent / "ai-engine-v0.md").read_text("utf-8")
        rows = re.findall(
            r"^\| (C0\d) [^|]+\| `(\w+)` \| `(\w+)` \| (.+?) \| (.+?) \|$", text, re.M
        )
        keys = ("id", "violation_type", "severity", "law_ref", "alternative")
        want = [tuple(c[k] or "(비어 있음)" for k in keys) for c in CRITERIA]
        self.assertEqual(rows, want)

    def test_alternatives_do_not_break_a_rule(self) -> None:
        """대신 쓸 표현이 규칙에 걸리지 않고, 확인하지 못한 조항만 비어 있다."""
        self.assertEqual(len(CRITERIA), 7)
        for c in CRITERIA:
            self.assertTrue(c["alternative"])
            self.assertEqual(rule_hits(c["alternative"], CRITERIA), [], c["id"])
        together = " ".join(c["alternative"] for c in CRITERIA)
        self.assertEqual(rule_hits(together, CRITERIA), [])
        self.assertEqual([c["id"] for c in CRITERIA if not c["law_ref"]], ["C04"])
        for c in CRITERIA:
            self.assertRegex(c["law_ref"], r"^$|^화장품법 제13조 제[12]항")

    def test_several_criteria(self) -> None:
        got = events.findings(CRITERIA, ["C07", "C04", "C02", "C01"])
        self.assertEqual(got["criterionIds"], ["C01", "C02", "C04", "C07"])
        self.assertEqual(
            got["violationTypes"], ["MEDICAL_MISCONCEPTION", "UNSUPPORTED_SUPERLATIVE"]
        )
        self.assertEqual(got["severity"], "HIGH")
        self.assertEqual(
            got["lawRef"],
            "화장품법 제13조 제1항 제1호 / 화장품법 제13조 제2항, 시행규칙 별표 5 제2호 사목",
        )
        self.assertEqual(got["alternative"].count(" / "), 3)
        self.assertEqual(events.findings(CRITERIA, ["C04"])["lawRef"], "")

    def test_words_that_need_an_operator(self) -> None:
        for text in (
            "치료제 아니에요",
            "낫지 않습니다",
            "낫 는 다 는 말은",
            "최고라는 글",
            "정정할게요",
        ):
            self.assertTrue(doubted(text), text)
        for text in ("부작용이 전혀 없어요", "끈적이지 않고 주름 개선", "", "최고예요"):
            self.assertFalse(doubted(text), text)
        self.assertTrue(doubted("최고예요", "아니에요"))

    def test_rule_version_follows_the_lists(self) -> None:
        changed = copy.deepcopy(CRITERIA)
        changed[0]["rule_words"].append("새 단어")
        now = events.rule_version(CRITERIA, ["아니"])
        self.assertEqual(now, events.rule_version(copy.deepcopy(CRITERIA), ["아니"]))
        self.assertNotEqual(now, events.rule_version(changed, ["아니"]))
        self.assertNotEqual(now, events.rule_version(CRITERIA, ["아니", "않"]))


if __name__ == "__main__":
    unittest.main()
