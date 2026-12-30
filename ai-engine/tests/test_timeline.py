import json
import os
import unittest
from unittest.mock import AsyncMock, patch
from uuid import uuid4

from fastapi import HTTPException
from starlette.requests import Request

from app.timeline import Answer, Window, analyze, timeline


class TimelineTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self) -> None:
        self.window = Window(
            keyId=uuid4(),
            products=["셔츠", "코트"],
            current=1,
            automatic=True,
            topics=["소재", "사이즈"],
            lines=["면이에요", "코트는 크게 나왔어요"],
        )

    @patch("app.timeline.generate")
    def test_switch(self, generate) -> None:
        """T-373-5 전환 전후의 발화가 다른 상품에 붙는다."""
        generate.return_value = Answer(target=2, line=2, rows=[[1, 1], [2, 2]]), 90, 20
        result = analyze(self.window)
        self.assertEqual([m["product"] for m in result["marks"]], [1, 2])
        generate.return_value = (
            Answer(target=0, line=0, rows=[[2, 2], [1, 1], [1, 2], [2, 2]]),
            90,
            20,
        )
        self.assertEqual(analyze(self.window)["marks"], [{"line": 2, "product": 1, "topic": 2}])
        generate.return_value = Answer(target=2, line=2, rows=[[1, 1], [2, 2]]), 90, 20
        self.window.automatic = False
        with self.assertRaises(ValueError):
            analyze(self.window)
        generate.return_value = Answer(target=0, line=0, rows=[[0, 1]]), 90, 20
        with self.assertRaises(ValueError):
            analyze(self.window)

    async def test_private(self) -> None:
        """T-373-6 인증 전에는 본문을 읽지 않고 가짜 모드에서는 외부 호출을 하지 않는다."""
        token = uuid4().hex

        async def body() -> dict:
            return {"type": "http.request", "body": self.window.model_dump_json().encode()}

        with (
            patch.dict(
                os.environ, TIMELINE_FAKE="true", TIMELINE_TOKEN=token, TIMELINE_ENABLED="true"
            ),
            patch("app.timeline.boto3.session.Session") as aws,
        ):
            for invalid in ([], [(b"authorization", b"Bearer wrong")]):
                read = AsyncMock(side_effect=body)
                with self.assertRaises(HTTPException) as error:
                    await timeline(Request({"type": "http", "headers": invalid}, read))
                self.assertEqual(error.exception.status_code, 403)
                read.assert_not_called()
            request = Request(
                {"type": "http", "headers": [(b"authorization", ("Bearer " + token).encode())]},
                body,
            )
            result = await timeline(request)
            self.assertEqual(result["inputTokens"], 0)
            self.assertNotIn(self.window.lines[0], json.dumps(result, ensure_ascii=False))
            aws.assert_not_called()

    @patch("app.timeline.http.client.HTTPSConnection")
    @patch("app.timeline.boto3.session.Session")
    def test_contract(self, session, connect) -> None:
        """T-373-15 비밀은 인증 헤더에만 넣고 미완료, 잘못된 모델, 잘못된 번호는 버린다."""
        key = uuid4().hex
        vault = session.return_value.client.return_value
        vault.get_secret_value.return_value = {"SecretString": key}
        connection = connect.return_value
        response = connection.getresponse.return_value
        response.status = 200
        output = {"target": 2, "line": 2, "rows": [[1, 1], [2, 2]]}
        payload = {
            "model": "gemma4:31b",
            "done": True,
            "done_reason": "stop",
            "message": {"content": json.dumps(output)},
            "prompt_eval_count": 100,
            "eval_count": 12,
        }
        with patch.dict(os.environ, TIMELINE_FAKE="false"):
            response.read.return_value = json.dumps(payload).encode()
            result = analyze(self.window)
            self.assertEqual((result["target"], result["line"]), (2, 2))
            self.assertEqual(result["marks"][1], {"product": 2, "topic": 2, "line": 2})
            vault.get_secret_value.assert_called_once_with(
                SecretId="tcomuse/timeline/ollama/" + str(self.window.keyId)
            )
            method, path, body, headers = connection.request.call_args.args
            self.assertEqual((method, path), ("POST", "/api/chat"))
            self.assertEqual(headers["Authorization"], "Bearer " + key)
            self.assertNotIn(key, body.decode())
            self.assertNotIn(str(self.window.keyId), body.decode())
            self.assertEqual(json.loads(body)["model"], "gemma4:31b")
            for bad in [
                {"model": "other"},
                {"done": False},
                {"done_reason": "length"},
                {"prompt_eval_count": True},
                {"eval_count": 385},
                {"eval_count": 0},
                {"message": {"content": json.dumps({**output, "rows": [[2, 3]]})}},
                {"message": {"content": json.dumps({**output, "target": False})}},
                {"message": {"content": json.dumps({**output, "line": 0})}},
            ]:
                response.read.return_value = json.dumps({**payload, **bad}).encode()
                with self.assertRaises(ValueError):
                    analyze(self.window)
            response.status = 401
            with self.assertRaises(ValueError):
                analyze(self.window)
            self.assertEqual(connection.close.call_count, connection.request.call_count)

    async def test_redaction(self) -> None:
        """T-373-16 검증 및 분석 실패 응답과 로그에 발화나 인증 정보가 없다."""
        token = uuid4().hex

        async def body() -> dict:
            return {"type": "http.request", "body": self.window.model_dump_json().encode()}

        scope = {"type": "http", "headers": [(b"authorization", ("Bearer " + token).encode())]}
        with (
            patch.dict(os.environ, TIMELINE_ENABLED="true", TIMELINE_TOKEN=token),
            patch("app.timeline.generate") as generate,
        ):
            generate.side_effect = ValueError(self.window.lines[0] + token)
            with (
                self.assertLogs("app.timeline", level="WARNING") as logs,
                self.assertRaises(HTTPException) as err,
            ):
                await timeline(Request(scope, body))
            self.assertEqual(err.exception.status_code, 502)
            self.assertNotIn(token, str(logs.output) + str(err.exception))
            self.assertNotIn(self.window.lines[0], str(logs.output) + str(err.exception))
            self.window.lines = []
            with self.assertRaises(HTTPException) as err:
                await timeline(Request(scope, body))
            self.assertEqual(err.exception.status_code, 400)
            generate.assert_called_once()
