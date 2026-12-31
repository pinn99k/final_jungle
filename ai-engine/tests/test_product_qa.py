import json
import os
import unittest
from unittest.mock import AsyncMock, Mock, patch
from uuid import uuid4

from fastapi import HTTPException
from starlette.requests import Request

from app.product_qa import MODEL, Fact, Question, ask, select


class ProductQaTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self) -> None:
        self.token = uuid4().hex
        self.data = Question(
            question="소재가 뭔가요?",
            facts=[Fact(label="소재", value="면"), Fact(label="관리 방법", value="손세탁")],
        )

    def request(self, mode: str, body: bytes | None = None) -> Request:
        headers = [
            (b"authorization", ("Bearer " + self.token).encode()),
            (b"x-product-qa-mode", mode.encode()),
        ]
        read = AsyncMock(
            return_value={
                "type": "http.request",
                "body": self.data.model_dump_json().encode() if body is None else body,
            }
        )
        return Request({"type": "http", "headers": headers}, read)

    @patch("app.product_qa.runtime")
    async def test_private(self, runtime: Mock) -> None:
        """T-374-2 인증·모드가 맞아야 하고 원문·추가 필드는 응답에 담지 않는다."""
        with patch.dict(os.environ, PRODUCT_QA_TOKEN=self.token, PRODUCT_QA_MODE="mock"):
            read = AsyncMock()
            with self.assertRaises(HTTPException) as err:
                await ask(Request({"type": "http", "headers": []}, read))
            self.assertEqual(err.exception.status_code, 403)
            read.assert_not_called()
            for mode, body, status in [
                ("bedrock", None, 503),
                ("mock", b"x" * 65537, 400),
                ("mock", json.dumps({**self.data.model_dump(), "lines": ["자막"]}).encode(), 400),
            ]:
                with self.assertRaises(HTTPException) as err:
                    await ask(self.request(mode, body))
                self.assertEqual(err.exception.status_code, status)
            self.assertEqual(
                await ask(self.request("mock")), {"rows": [1], "inputTokens": 0, "outputTokens": 0}
            )
            self.data.question = "방금 입은 사이즈는?"
            self.assertEqual((await ask(self.request("mock")))["rows"], [])
            os.environ["PRODUCT_QA_MODE"] = "off"
            with self.assertRaises(HTTPException) as err:
                await ask(self.request("off"))
            self.assertEqual(err.exception.status_code, 503)
        runtime.assert_not_called()

    @patch("app.product_qa.runtime")
    def test_bedrock_contract(self, runtime: Mock) -> None:
        """T-374-1 Nova Micro에서 고른 번호와 사용량만 전달한다."""
        api = runtime.return_value.converse
        block = {"text": '{"rows":[2,1]}'}
        response = {
            "stopReason": "end_turn",
            "output": {"message": {"content": [block]}},
            "usage": {"inputTokens": 450, "outputTokens": 8},
        }
        api.return_value = response
        self.assertEqual(
            select(self.data, "bedrock"), {"rows": [2, 1], "inputTokens": 450, "outputTokens": 8}
        )
        args = api.call_args.kwargs
        self.assertEqual(args["modelId"], MODEL)
        payload = json.loads(args["messages"][0]["content"][0]["text"])
        self.assertEqual(
            payload,
            {
                "question": self.data.question,
                "facts": [[1, "소재", "면"], [2, "관리 방법", "손세탁"]],
            },
        )
        for rows in ([0], [3], [-1], [1, 1], [True], ["1"], [1.0], None):
            block["text"] = json.dumps({"rows": rows})
            with self.assertRaises(ValueError):
                select(self.data, "bedrock")
        for text in ("없는 답변", '{"rows":[1],"answer":"허위"}', '{"rows":[]}\n{}'):
            block["text"] = text
            with self.assertRaises(ValueError):
                select(self.data, "bedrock")
        block["text"] = '{"rows":[]}'
        self.assertEqual(select(self.data, "bedrock")["rows"], [])
        for invalid in (
            {"stopReason": "max_tokens"},
            {"usage": {"inputTokens": 1, "outputTokens": 65}},
        ):
            api.return_value = {**response, **invalid}
            with self.assertRaises(ValueError):
                select(self.data, "bedrock")

    @patch("app.product_qa.runtime")
    async def test_closed(self, runtime: Mock) -> None:
        """T-374-3 너무 큰 입력과 시간 초과를 거절하고 질문 원문을 남기지 않는다."""
        self.data.facts = [Fact(label="설명", value="한" * 5000)] * 3
        with self.assertRaises(ValueError):
            select(self.data, "bedrock")
        runtime.assert_not_called()
        self.data.facts = [Fact(label="소재", value="면")]
        runtime.return_value.converse.side_effect = TimeoutError(self.data.question + self.token)
        with (
            patch.dict(os.environ, PRODUCT_QA_TOKEN=self.token, PRODUCT_QA_MODE="bedrock"),
            self.assertLogs("app.product_qa", level="WARNING") as captured,
            self.assertRaises(HTTPException) as err,
        ):
            await ask(self.request("bedrock"))
        self.assertEqual(err.exception.status_code, 502)
        for secret in (self.token, self.data.question):
            self.assertNotIn(secret, str(captured.output) + str(err.exception))
