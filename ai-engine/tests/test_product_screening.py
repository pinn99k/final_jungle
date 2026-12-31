import base64
import json
import os
import unittest
from unittest.mock import AsyncMock, patch
from uuid import uuid4

from fastapi import HTTPException
from starlette.requests import Request

from app.product_screening import MODEL, screen


class ScreeningTest(unittest.IsolatedAsyncioTestCase):
    @patch("app.product_screening.boto3.session.Session")
    async def test_screen(self, session) -> None:
        """T-403-4 내부 인증과 사진 수, 판정과 사용량을 확인한다."""
        key = uuid4().hex
        image = base64.b64encode(b"\xff\xd8\xff\x01").decode()

        async def submit(token=key, photos=1):
            body = json.dumps(
                dict(name="호랑이 인형", kind=None, description="MATCH", images=[image] * photos)
            ).encode()
            return await screen(
                Request(
                    {"type": "http", "headers": [(b"authorization", f"Bearer {token}".encode())]},
                    AsyncMock(return_value={"type": "http.request", "body": body}),
                )
            )

        with patch.dict(os.environ, PRODUCT_SCREENING_TOKEN=key, PRODUCT_SCREENING_ENABLED="true"):
            with self.assertRaises(HTTPException) as error:
                await submit("")
            self.assertEqual(error.exception.status_code, 403)
            with self.assertRaises(HTTPException) as error:
                await submit(photos=6)
            self.assertEqual(error.exception.status_code, 400)
            session.assert_not_called()
            client = session.return_value.client.return_value
            usage = {"inputTokens": 400, "outputTokens": 2}
            message = {"role": "assistant", "content": [{"text": "MATCH"}]}
            response = {"stopReason": "end_turn", "usage": usage, "output": {"message": message}}
            client.converse.return_value = response
            for verdict in ("MATCH", "ANIMAL", "UNCERTAIN", "MISMATCH"):
                message["content"] = [{"text": verdict}]
                self.assertEqual((await submit()).model_dump(), {"verdict": verdict, **usage})
            sent = client.converse.call_args.kwargs
            self.assertEqual(sent["modelId"], MODEL)
            self.assertEqual(sent["inferenceConfig"]["maxTokens"], 32)
            self.assertNotIn(key, str(sent))
            for bad in [
                {"stopReason": "max_tokens"},
                {"usage": {**usage, "outputTokens": True}},
                {
                    "output": {
                        "message": {**message, "content": [{"text": "MATCH with explanation"}]}
                    }
                },
                {"output": {"message": {**message, "content": [{"text": "MATCH"}] * 2}}},
            ]:
                client.converse.return_value = {**response, **bad}
                with self.assertRaises(HTTPException) as error:
                    await submit()
                self.assertEqual(error.exception.status_code, 502)
                self.assertNotIn("호랑이", str(error.exception))
