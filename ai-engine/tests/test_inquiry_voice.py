import os
import unittest
from collections.abc import AsyncIterator
from typing import Any
from unittest.mock import AsyncMock, patch
from uuid import uuid4

from fastapi import HTTPException
from starlette.requests import Request

from app.inquiry_voice import MAX_BYTES, PIECE, draft, selected

KEY = uuid4().hex


def request(pcm: bytes = bytes(PIECE), token: str = KEY, mode: str = "mock") -> Request:
    return Request(
        {
            "type": "http",
            "headers": [
                (b"authorization", f"Bearer {token}".encode()),
                (b"x-voice-mode", mode.encode()),
                (b"content-type", b"application/octet-stream"),
            ],
        },
        AsyncMock(return_value={"type": "http.request", "body": pcm}),
    )


class Audio:
    def __init__(self) -> None:
        self.received = bytearray()
        self.closed = False
        self.finished = False

    async def send(self, chunk: bytes) -> None:
        self.received.extend(chunk)

    async def finish(self) -> None:
        self.finished = True

    async def close(self) -> None:
        self.closed = True

    async def results(self) -> AsyncIterator[dict[str, Any]]:
        yield {"IsPartial": True, "Alternatives": [{"Transcript": "기계 세탁 가능"}]}
        yield {
            "IsPartial": False,
            "Alternatives": [
                {"Transcript": "안녕하세요. 30도 이하로 손세탁하세요. 건조기는 안 돼요."}
            ],
        }


class VoiceTest(unittest.IsolatedAsyncioTestCase):
    """T-486-3 별도 녹음의 인증, 상한과 문장 선택을 실제 호출 없이 시험한다."""

    @patch("app.inquiry_voice.boto3.session.Session")
    @patch("app.inquiry_voice.TranscribeStream.open")
    async def test_mock_and_disabled(self, connect: AsyncMock, session: Any) -> None:
        for mode, req, status in [
            ("off", request(), 503),
            ("aws", request(), 503),
            ("mock", request(token=""), 403),
            ("mock", request(pcm=b""), 400),
            ("mock", request(pcm=b"ab"), 400),
            ("mock", request(pcm=bytes(MAX_BYTES + 1)), 400),
        ]:
            with (
                patch.dict(os.environ, INQUIRY_VOICE_TOKEN=KEY, INQUIRY_VOICE_MODE=mode),
                self.assertRaises(HTTPException) as raised,
            ):
                await draft(req)
            self.assertEqual(raised.exception.status_code, status)
        with patch.dict(os.environ, INQUIRY_VOICE_TOKEN=KEY, INQUIRY_VOICE_MODE="mock"):
            response = await draft(request(pcm=bytes(MAX_BYTES)))
            self.assertEqual(set(response), {"draft"})
            self.assertIn("모의", response["draft"])
        connect.assert_not_called()
        session.assert_not_called()

    @patch("app.inquiry_voice.boto3.session.Session")
    @patch("app.inquiry_voice.TranscribeStream.open")
    async def test_only_final_sentences(self, connect: AsyncMock, session: Any) -> None:
        stream = Audio()
        connect.return_value = stream
        runtime = session.return_value.client.return_value
        part = {"text": "[2,3]"}
        runtime.converse.return_value = {
            "stopReason": "end_turn",
            "output": {"message": {"role": "assistant", "content": [part]}},
        }
        with patch.dict(os.environ, INQUIRY_VOICE_TOKEN=KEY, INQUIRY_VOICE_MODE="aws"):
            result = await draft(request(mode="aws"))
            self.assertEqual(result, {"draft": "30도 이하로 손세탁하세요. 건조기는 안 돼요."})
            self.assertEqual(stream.received, bytes(PIECE))
            self.assertTrue(stream.closed and stream.finished)
            self.assertNotIn("기계 세탁", str(runtime.converse.call_args))
            part["text"] = "[2]"
            with (
                self.assertLogs("app.inquiry_voice") as caught,
                self.assertRaises(HTTPException) as error,
            ):
                await draft(request(mode="aws"))
            self.assertEqual(error.exception.status_code, 503)
            self.assertNotIn("건조기", str(caught.output))
            self.assertNotIn(KEY, str(caught.output))

    def test_no_invented_or_missing_conditions(self) -> None:
        lines = ["안녕하세요.", "이틀이면 도착해요.", "가격은 5천 원입니다.", "제주는 불가합니다."]
        for term in ("다섯 개가 들어 있어요.", "두 팩입니다.", "개봉 후에는 냉장 보관하세요."):
            with self.subTest(term=term), self.assertRaises(ValueError):
                selected([term, "상온에 보관하세요."], "[2]")
        self.assertEqual(
            selected(["감사합니다.", "두 팩입니다.", "두 팩입니다."], "[2]"), "두 팩입니다."
        )
        for ids in (
            "[1]",
            "[2,4]",
            "[2,3]",
            "[3,2,4]",
            "[0]",
            "[2,3,4,5]",
            "[2,2,3,4]",
            "[true,2,3,4]",
            "[]",
            "가격은 100원",
        ):
            with self.subTest(ids=ids), self.assertRaises(ValueError):
                selected(lines, ids)
        self.assertEqual(selected(lines, "[2,3,4]"), " ".join(lines[1:]))
        with self.assertRaises(ValueError):
            selected(["가" * 501], "[1]")
