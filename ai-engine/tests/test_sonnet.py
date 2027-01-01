import json
import re
import tempfile
import unittest
from datetime import date
from pathlib import Path

import httpx2
from anthropic import AnthropicBedrock, DefaultHttpxClient

from app import claims, sonnet
from app.budget import DailyBudget, OverBudget
from app.scripts import Script, WriterFailure
from app.sonnet import SonnetWriter
from tests.test_scripts import MATERIAL

QUESTIONS = {"questions": [{"product_id": 7, "question": "모자를 뗄 수 있나요?"}]}


def story(**changed: object) -> dict[str, object]:
    return {
        "product_id": 7,
        "topic": "가격",
        "must": [],
        "facts": [],
        "when": ["처음 꺼낼 때"],
        "examples": ["{가격}이에요."],
    } | changed


def script(*stories: dict[str, object]) -> dict[str, object]:
    return {
        "plan": "순서대로",
        "order": [7],
        "worries": [],
        "stories": list(stories),
        "events": [],
    }


def reply(text: str, stop_reason: str = "end_turn") -> httpx2.Response:
    return httpx2.Response(
        200,
        json={
            "id": "msg_1",
            "type": "message",
            "role": "assistant",
            "model": "claude-sonnet-5-6",
            "content": [
                {"type": "thinking", "thinking": "", "signature": "s"},
                {"type": "text", "text": text},
            ],
            "stop_reason": stop_reason,
            "stop_sequence": None,
            "usage": {"input_tokens": 10_000, "output_tokens": 5_000},
        },
    )


class SonnetTest(unittest.TestCase):
    """AWS까지 가지 않는다. 보낼 요청을 가로채 정해 둔 답을 준다."""

    def setUp(self) -> None:
        self.sent: list[httpx2.Request] = []
        self.budget = DailyBudget(2.0)

    def writer(self, answer: httpx2.Response | Exception) -> SonnetWriter:
        def respond(request: httpx2.Request) -> httpx2.Response:
            self.sent.append(request)
            if isinstance(answer, Exception):
                raise answer
            return answer

        client = AnthropicBedrock(
            aws_region="ap-northeast-2",
            aws_access_key="test",
            aws_secret_key="test",
            max_retries=0,
            http_client=DefaultHttpxClient(transport=httpx2.MockTransport(respond)),
        )
        return SonnetWriter(client, self.budget)

    def test_request(self) -> None:
        """T-322-20 정한 모델에 지시문, 상품 정보, 답의 모양을 보낸다."""
        asked = self.writer(reply(json.dumps(QUESTIONS))).ask(MATERIAL)
        self.assertEqual(asked.model_dump(), QUESTIONS)
        [request] = self.sent
        self.assertIn("global.anthropic.claude-sonnet-5-6", str(request.url))
        body = json.loads(request.content)
        self.assertEqual(json.loads(body["messages"][0]["content"])["products"][0]["id"], 7)
        self.assertEqual(body["output_config"]["effort"], "medium")
        self.assertEqual(body["output_config"]["format"]["type"], "json_schema")
        self.assertLess(request.extensions["timeout"]["read"], 60, "백엔드가 기다리는 1분보다 짧다")

    def test_never_calls_twice_by_itself(self) -> None:
        """T-322-21 패키지가 저절로 다시 부르면 그 돈은 상한에 잡히지 않는다."""
        self.assertEqual(sonnet.load()._client.max_retries, 0)

    def test_unusable_answer(self) -> None:
        """T-322-20 끝까지 오지 않은 답, 모양이 틀린 답, 오류와 시간 초과는 버린다."""
        right = json.dumps(QUESTIONS)
        for answer in (
            reply(right, "max_tokens"),
            reply(right, "refusal"),
            reply("{}"),
            reply("죄송하지만"),
            httpx2.Response(429, json={"message": "Too many requests"}),
            httpx2.ReadTimeout("늦음"),
        ):
            with self.subTest(answer), self.assertRaises(WriterFailure):
                self.writer(answer).ask(MATERIAL)
        self.assertEqual(len(self.sent), 6, "여기서는 다시 부르지 않는다")

    def test_failure_hides_what_was_written(self) -> None:
        """T-322-20 버린 까닭은 기록에 남으므로 AI가 쓴 글이 들어가지 않는다."""
        wrong = json.dumps({"questions": [{"product_id": "비밀", "question": "비밀"}]})
        with self.assertRaises(WriterFailure) as failure:
            self.writer(reply(wrong)).ask(MATERIAL)
        self.assertNotIn("비밀", str(failure.exception))

    def test_over_budget(self) -> None:
        """T-322-21 오늘 쓸 돈이 모자라면 AWS를 부르지 않는다."""
        self.budget.reserve(1.99)
        with self.assertRaises(WriterFailure):
            self.writer(reply(json.dumps(QUESTIONS))).ask(MATERIAL)
        self.assertEqual(self.sent, [])

    def test_pays_what_was_used(self) -> None:
        """T-322-21 답이 오면 쓴 토큰만큼만, 오지 않으면 잡아 둔 만큼 쓴 것으로 센다."""
        self.writer(reply(json.dumps(QUESTIONS))).ask(MATERIAL)
        # 입력 1만 개 $0.02, 출력 5천 개 $0.05
        self.budget.reserve(1.92)
        self.budget = DailyBudget(2.0)
        with self.assertRaises(WriterFailure):
            self.writer(httpx2.ReadTimeout("늦음")).ask(MATERIAL)
        with self.assertRaises(OverBudget):
            self.budget.reserve(1.95)

    def test_drops_wrong_examples(self) -> None:
        """T-322-22 근거에 없는 숫자, 손님을 돌려보내는 말, 지킬 수 없는 약속은 뺀다."""
        written = script(
            story(
                must=["price"],
                facts=["p7.price", "p7.name", "q1"],
                examples=[
                    "{가격}이에요.",
                    "겨울에 3년은 입어요.",
                    "모자가 싫으시면 넘기셔도 돼요.",
                    "사장님께 바로 물어볼게요.",
                ],
            ),
            story(topic="무게", examples=["960g이에요."]),
            story(topic="조용할 때", examples=["하나만 여쭤볼게요. 언제 입으세요?"]),
        )
        got = self.writer(reply(json.dumps(written))).write(MATERIAL)
        self.assertEqual(
            [each.examples for each in got.stories],
            [["{가격}이에요."], ["하나만 여쭤볼게요. 언제 입으세요?"]],
        )

    def test_count_left(self) -> None:
        """T-322-36 남은 수량은 숫자가 아닌 말로 적어도 뺀다. 다른 것을 세는 말은 남긴다."""
        for wrong in (
            "코트는 남은 게 하나라 먼저 말씀드려요.",
            "블랙은 한 벌밖에 안 남았어요.",
            "하나만 딱 남았어요.",
            "몇 개 안 남았어요.",
            "재고가 이제 두 개예요.",
            "마지막 한 벌이에요.",
            "두 벌 남은 코트예요.",
        ):
            self.assertTrue(claims.is_wrong(wrong), wrong)
        for right in (
            "주머니가 두 개라 손이 남아요.",
            "두 개 먹고 남은 건 얼려 두세요.",
            "남은 반찬 한 개씩 담기 좋아요.",
            "방송이 얼마 안 남았어요.",
            "마지막으로 하나만 여쭤볼게요.",
            "마지막 한 장까지 바삭해요.",
            "{상품}이 {남은 수량}개 남았어요.",
        ):
            self.assertFalse(claims.is_wrong(right), right)

    def test_number_with_ground(self) -> None:
        """T-322-22 그 이야기가 근거로 적은 칸에 있는 숫자는 말한다."""
        product = MATERIAL.products[0].model_copy(update={"description": "무게는 1,180g이에요."})
        material = MATERIAL.model_copy(update={"products": [product]})
        for facts, left in ((["p7.description"], 1), (["p7.name"], 0)):
            written = Script.model_validate(
                script(story(), story(facts=facts, examples=["1180g이에요."]))
            )
            got = claims.without_wrong_examples(written, material)
            self.assertEqual(len(got.stories) - 1, left)

    def test_event_lines(self) -> None:
        """T-322-34 일이 생겼을 때 하는 말에서 지어낸 숫자를 빼고, 다 빠져도 대본은 남긴다."""
        written = script(story()) | {
            "events": [
                {"event": "LOW_STOCK", "examples": ["{남은 수량}개 남았어요.", "3개 남았어요."]},
                {"event": "ORDER_RUSH", "examples": ["방금 12건이 들어왔어요."]},
            ]
        }
        got = self.writer(reply(json.dumps(written))).write(MATERIAL)
        self.assertEqual(
            [(each.event, each.examples) for each in got.events],
            [("LOW_STOCK", ["{남은 수량}개 남았어요."]), ("ORDER_RUSH", [])],
        )

    def test_must_story_cannot_be_dropped(self) -> None:
        """T-322-22 꼭 할 말에 쓸 예시가 남지 않으면 대본을 버린다."""
        written = script(story(must=["price"], examples=["9만 원이에요."]), story())
        with self.assertRaises(WriterFailure):
            self.writer(reply(json.dumps(written))).write(MATERIAL)


class DailyBudgetTest(unittest.TestCase):
    def setUp(self) -> None:
        self.day = date(2026, 12, 29)
        self.budget = DailyBudget(1.0, lambda: self.day)

    def test_new_day(self) -> None:
        """T-322-21 한국 날짜가 바뀌면 처음부터 센다."""
        self.budget.reserve(1.0)
        with self.assertRaises(OverBudget):
            self.budget.reserve(0.01)
        self.day = date(2026, 12, 30)
        self.budget.reserve(1.0)

    def test_settle_after_midnight(self) -> None:
        """T-322-21 어제 부른 것의 답이 늦게 와도 오늘 쓸 돈이 늘지 않는다."""
        yesterday = self.budget.reserve(0.9)
        self.day = date(2026, 12, 30)
        self.budget.reserve(1.0)
        self.budget.settle(yesterday, 0.9, 0.1)
        with self.assertRaises(OverBudget):
            self.budget.reserve(0.01)

    def test_goes_on_after_restart(self) -> None:
        """T-322-38 적어 둘 파일을 주면 껐다 켜도 이어서 센다. 날짜가 바뀌면 처음부터 센다."""
        with tempfile.TemporaryDirectory() as folder:
            file = Path(folder) / "spent.json"

            def budget() -> DailyBudget:
                return DailyBudget(1.0, lambda: self.day, file)

            first = budget()
            first.settle(first.reserve(0.9), 0.9, 0.7)
            budget().reserve(0.2)
            with self.assertRaises(OverBudget):
                budget().reserve(0.2)
            self.day = date(2026, 12, 30)
            budget().reserve(1.0)
            file.write_text("깨짐")
            with self.assertLogs("uvicorn.error"), self.assertRaises(OverBudget):
                budget().reserve(0.01)

    def test_does_not_call_when_it_cannot_write_down(self) -> None:
        """T-322-38 쓴 돈을 적지 못하면 부르지 않는다."""
        budget = DailyBudget(1.0, lambda: self.day, Path("/없는 폴더/spent.json"))
        with self.assertRaises(OverBudget):
            budget.reserve(0.1)

    def test_log_tells_paid_from_held(self) -> None:
        """T-322-38 로그는 확인한 요금과, 답을 모르는 부름에 넉넉히 잡은 값을 나눠 적는다."""
        self.budget.reserve(0.3)  # 도중에 끊어 답이 오지 않는다
        day = self.budget.reserve(0.3)
        with self.assertLogs("uvicorn.error", "INFO") as logs:
            self.budget.settle(day, 0.3, 0.1)
        told = [float(n) for n in re.findall(r"\$([\d.]+)", logs.output[0])]
        self.assertEqual(told, [0.1, 0.1, 0.3, 0.4, 1.0])


if __name__ == "__main__":
    unittest.main()
