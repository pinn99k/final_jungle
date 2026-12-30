import asyncio
import datetime as dt
import json
import os
import unittest
from collections.abc import AsyncIterator
from functools import partial
from unittest.mock import patch

from websockets.asyncio.client import connect
from websockets.asyncio.server import ServerConnection, serve
from websockets.frames import Opcode

from app import transcribe
from app.transcribe import Line, Lines, TranscribeStream, decode_event, encode_event, signed_url

KEYS = {"AccessKeyId": "test-id", "SecretAccessKey": "test-secret", "Token": "test/token="}


def result(words: str, stable: int = 0, partial: bool = True, id: str = "1") -> dict:
    """'안녕 하세요 .'처럼 띄어 쓴 말. 단어마다 1초이고, 앞의 stable개는 바뀌지 않는다."""
    items = [
        {
            "Content": word,
            "Type": "punctuation" if word in ".?" else "pronunciation",
            "StartTime": float(i),
            "EndTime": float(i + 1),
            "Stable": i < stable,
        }
        for i, word in enumerate(words.split())
    ]
    return {"ResultId": id, "IsPartial": partial, "Alternatives": [{"Items": items}]}


class LinesTest(unittest.TestCase):
    def test_waits_until_words_settle(self) -> None:
        """T-180 바뀔 수 있는 글자는 보내지 않고, 정해진 글자를 한 번만 보낸다."""
        lines = Lines()
        self.assertEqual(lines.update(result("안녕 하세")), [])
        self.assertEqual(
            lines.update(result("안녕 하세요 .", stable=3)), [Line(0.0, "안녕 하세요.")]
        )
        self.assertEqual(
            lines.update(result("안녕 하세요 . 이 옷은", partial=False)), [Line(3.0, "이 옷은")]
        )
        self.assertEqual(
            lines.update(result("다음 말", partial=False, id="2")), [Line(0.0, "다음 말")]
        )

    def test_long_talk_is_cut_at_three_seconds(self) -> None:
        """T-180 쉬지 않고 말해도 3초가 지나면 정해진 데까지 보낸다."""
        lines = Lines()
        lines.update(result("이 옷은 정말 가벼", stable=3))
        self.assertEqual(lines.tick(2.9), [])
        self.assertEqual(lines.tick(3.0), [Line(0.0, "이 옷은 정말")])
        self.assertEqual(lines.tick(3.1), [])
        # 마침표만 따로 온 것은 버린다.
        self.assertEqual(lines.update(result("이 옷은 정말 .", partial=False)), [])


class TranscribeTest(unittest.IsolatedAsyncioTestCase):
    def test_event_round_trip(self) -> None:
        headers, body = decode_event(encode_event(b"\1\2"))
        self.assertEqual((headers[":event-type"], body), ("AudioEvent", b"\1\2"))
        with self.assertRaises(ValueError):
            decode_event(encode_event(b"\1\2") + b"\0")

    def test_signed_url(self) -> None:
        with patch.dict(os.environ, {"AWS_REGION": "ap-northeast-2"}):
            url = signed_url(KEYS, dt.datetime(2026, 12, 27, tzinfo=dt.UTC))
        self.assertTrue(
            url.startswith("wss://transcribestreaming.ap-northeast-2.amazonaws.com:8443/")
        )
        self.assertIn("X-Amz-Security-Token=test%2Ftoken%3D", url)
        self.assertRegex(url, r"&X-Amz-Signature=[0-9a-f]{64}$")

    async def talk(self, *answers: bytes) -> AsyncIterator[dict]:
        """AWS인 척하는 서버에 이어 소리 한 조각을 보내고, 온 글자를 하나씩 준다."""

        async def aws(socket: ServerConnection) -> None:
            self.heard = decode_event(await socket.recv())
            for answer in answers:
                await socket.send(answer)

        async with serve(aws, "127.0.0.1", 0) as server:
            port = server.sockets[0].getsockname()[1]
            stream = await TranscribeStream.open(f"ws://127.0.0.1:{port}")
            await stream.send(b"\1\2")
            async for each in stream.results():
                yield each
            await stream.close()

    async def test_stream(self) -> None:
        """T-180 받아쓰기 서버와 정한 형식으로 주고받는다."""
        body = json.dumps({"Transcript": {"Results": [result("안녕")]}}).encode()
        answer = event(body, b":event-type", b"TranscriptEvent")
        self.assertEqual([each async for each in self.talk(answer)], [result("안녕")])
        self.assertEqual(self.heard[1], b"\1\2")

    async def test_stream_failure(self) -> None:
        """T-184 받아쓰기 서버가 실패를 알리면 끊긴 것으로 다루고, 종류만 로그에 남긴다."""
        broken = event(b'{"Message": "secret"}', b":exception-type", b"LimitExceededException")
        with self.assertLogs("uvicorn.error") as logs, self.assertRaises(ConnectionError):
            _ = [each async for each in self.talk(broken)]
        self.assertIn("LimitExceededException", logs.output[0])
        self.assertNotIn("secret", logs.output[0])

    async def test_stays_open_without_pong(self) -> None:
        """T-180 받아쓰기 서버가 웹소켓의 확인 신호에 답하지 않아도 끊기지 않는다."""

        async def aws(socket: ServerConnection) -> None:
            send = socket.protocol.send_frame
            socket.protocol.send_frame = lambda f: None if f.opcode is Opcode.PONG else send(f)
            async for _ in socket:
                pass

        # 라이브러리의 기본값은 20초마다 묻고 20초를 기다린다. 시험에서는 짧게 바꾼다.
        impatient = partial(connect, ping_interval=0.05, ping_timeout=0.05)
        async with serve(aws, "127.0.0.1", 0) as server:
            port = server.sockets[0].getsockname()[1]
            with patch.object(transcribe, "connect", impatient):
                stream = await TranscribeStream.open(f"ws://127.0.0.1:{port}")
            for _ in range(10):
                await stream.send(b"\1\2")
                await asyncio.sleep(0.05)
            await stream.close()

    def test_keys_from_server_role(self) -> None:
        """T-180 환경 변수에 키가 없으면 EC2 서버에 붙은 역할의 키를 쓴다."""
        answers = iter(["seen", "my-role\n", json.dumps(KEYS)])
        with (
            patch.dict(os.environ, {"AWS_ACCESS_KEY_ID": "", "AWS_SECRET_ACCESS_KEY": ""}),
            patch.object(transcribe, "_metadata", side_effect=lambda *_: next(answers)) as read,
        ):
            self.assertEqual(transcribe.credentials(), KEYS)
        self.assertTrue(read.call_args.args[1].endswith("/my-role"))


def event(body: bytes, name: bytes, value: bytes) -> bytes:
    """AWS가 보내는 답 하나."""
    kind = b"exception" if name == b":exception-type" else b"event"
    headers = b"".join(
        bytes([len(k)]) + k + b"\7" + len(v).to_bytes(2) + v
        for k, v in ((name, value), (b":message-type", kind))
    )
    size = 16 + len(headers) + len(body)
    return size.to_bytes(4) + len(headers).to_bytes(4) + b"\0" * 4 + headers + body + b"\0" * 4


if __name__ == "__main__":
    unittest.main()
