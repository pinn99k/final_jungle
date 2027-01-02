"""시험용 대본 쓰기. 진짜 서버는 부르지 않는다."""

import json
import os
import unittest
from unittest.mock import patch

import httpx2

from app import ollama_writer, scripts
from app.budget import DailyBudget, OverBudget
from app.host.ollama import Settings, purse
from app.ollama_writer import OllamaWriter
from app.scripts import WriterFailure
from tests.test_scripts import MATERIAL
from tests.test_sonnet import story

GIVEN = Settings("test-secret", "kimi-k3.1-pro", "gemma4:31b", 1.0)
HELLO = story(product_id=None, must=["ai"], examples=["저는 AI 진행자예요."])
PRICED = story(must=["price"], facts=["p7.price"])


def script(*stories: dict, **changed: object) -> dict:
    return {"plan": "순서대로", "order": [7], "worries": [], "stories": list(stories)} | changed


def lines(text: str, reason: str = "stop") -> httpx2.Response:
    parts = [{"message": {"content": each}, "done": False} for each in (text[:9], text[9:])]
    end = {"message": {"content": ""}, "done": True, "done_reason": reason}
    end |= {"prompt_eval_count": 10_000, "eval_count": 5_000}
    return httpx2.Response(200, text="\n".join(map(json.dumps, [*parts, end])) + "\n")


class OllamaWriterTest(unittest.TestCase):
    def setUp(self) -> None:
        self.sent: list[httpx2.Request] = []
        self.budget = DailyBudget(1.0)

    def writer(self, answer: httpx2.Response | Exception) -> OllamaWriter:
        def respond(request: httpx2.Request) -> httpx2.Response:
            self.sent.append(request)
            if isinstance(answer, Exception):
                raise answer
            return answer

        client = httpx2.Client(transport=httpx2.MockTransport(respond))
        return OllamaWriter(GIVEN, client, self.budget)

    def write(self, written: dict) -> scripts.Script:
        return self.writer(lines("```json\n" + json.dumps(written) + "\n```")).write(MATERIAL)

    def test_request(self) -> None:
        """T-322-39 진행자의 모델에 지시문과 상품 정보, 답의 모양을 보낸다."""
        got = self.write(script(HELLO, PRICED))
        self.assertEqual([each.must for each in got.stories], [["ai"], ["price"]])
        [request] = self.sent
        body = json.loads(request.content)
        self.assertEqual((body["model"], body["think"]), ("kimi-k3.1-pro", False))
        self.assertIn("examples", body["messages"][0]["content"])
        self.assertEqual(json.loads(body["messages"][1]["content"])["products"][0]["id"], 7)

    def test_keeps_what_can_be_used(self) -> None:
        """T-322-39 틀린 이야기만 빼고, 잊은 '꼭 할 말' 표시는 채운다."""
        got = self.write(
            script(
                HELLO | {"must": []},
                PRICED | {"must": None},
                story(product_id=99, topic="모르는 상품"),
                story(topic="지어낸 근거", facts=["p7.방수"], examples=["비도 막아요."]),
                story(topic="지어낸 숫자", examples=["960g이에요."]),
                story(topic="빈 이야기", examples=[]),
                story(product_id=None, topic="상품 없는 가격"),
                story(topic="두께", facts=["p7.두께"], examples=["두께는 보통이에요."]),
                order=[99, 7],
                events=[
                    {"event": "SOLD_OUT", "examples": ["{상품}이 다 나갔어요."]},
                    {"event": "MADE_UP", "examples": ["네"]},
                ],
            )
        )
        self.assertEqual([each.topic for each in got.stories], ["가격", "가격", "두께"])
        self.assertEqual([each.must for each in got.stories], [["ai"], ["price"], []])
        self.assertEqual(got.order, [7])
        self.assertEqual([each.event for each in got.events], ["SOLD_OUT"])

    def test_unusable_answer(self) -> None:
        """T-322-39 가격이나 AI라는 말이 없는 대본, 잘린 답, 오류는 버린다."""
        for answer in (
            lines(json.dumps(script(HELLO))),
            lines(json.dumps(script(PRICED))),
            lines(json.dumps(script(HELLO, PRICED)), "length"),
            lines("죄송하지만"),
            lines("[]"),
            httpx2.Response(200, text="깨진 줄\n"),
            httpx2.Response(503),
            httpx2.ReadTimeout("늦음"),
        ):
            with self.subTest(answer), self.assertRaises(WriterFailure):
                self.budget = DailyBudget(1.0)
                self.writer(answer).write(MATERIAL)
        self.assertEqual(len(self.sent), 8, "여기서는 다시 부르지 않는다")

    def test_questions(self) -> None:
        """T-322-39 방송에 없는 상품을 물은 것은 뺀다."""
        asked = [{"product_id": id, "question": "모자를 뗄 수 있나요?"} for id in (7, 99, None)]
        got = self.writer(lines(json.dumps({"questions": asked}))).ask(MATERIAL)
        self.assertEqual([each.product_id for each in got.questions], [7, None])

    def test_shares_budget(self) -> None:
        """T-322-39 진행자가 쓴 돈까지 합쳐 상한에 닿으면 부르지 않는다."""
        # 넣기 1만 개 $0.02, 받기 5천 개 $0.05
        self.write(script(HELLO, PRICED))
        self.budget.reserve(0.92)
        with self.assertRaises(OverBudget):
            self.budget.reserve(0.02)
        with self.assertRaises(WriterFailure):
            self.write(script(HELLO, PRICED))
        self.assertEqual(len(self.sent), 1)

    def test_gives_up(self) -> None:
        """T-315-34 그만두라고 하면 받던 답을 끊고, 받은 만큼만 쓴 돈으로 센다."""
        asked = iter([False, False, True])
        text = json.dumps(script(HELLO, PRICED))
        with self.assertRaises(WriterFailure):
            self.writer(lines(text)).write(MATERIAL, lambda: next(asked))
        self.assertGreater(self.budget.used(), 0)
        self.assertLess(self.budget.used(), 0.05)
        with self.assertRaises(WriterFailure):
            self.writer(lines(text)).write(MATERIAL, lambda: True)
        self.assertEqual(len(self.sent), 1, "그만두라고 한 뒤에는 부르지 않는다")

    def test_load(self) -> None:
        """T-322-39 키, 모델, 상한이 다 있어야 켜지고, 상한은 진행자와 같은 것이다."""
        given = {"SCRIPT_WRITER": "ollama", "AI_HOST_MODEL": "kimi-k3.1-pro"}
        full = given | {"OLLAMA_API_KEY": "test-secret", "AI_HOST_DAILY_USD": "1"}
        self.addCleanup(scripts.load_writer.cache_clear)
        self.addCleanup(purse.cache_clear)
        with patch.dict(os.environ, given, clear=True), self.assertRaises(LookupError):
            scripts.load_writer()
        with patch.dict(os.environ, full, clear=True):
            self.assertIs(scripts.load_writer()._budget, purse(1.0))
            self.assertIsInstance(scripts.load_writer(), ollama_writer.OllamaWriter)
