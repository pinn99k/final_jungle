import asyncio
import contextlib
import http.server
import json
import logging
import os
import threading
import time
import unittest
from collections.abc import Iterator
from unittest.mock import patch

import uvicorn
from websockets.asyncio.client import connect
from websockets.asyncio.server import ServerConnection, serve
from websockets.exceptions import ConnectionClosed

from app import speech, transcribe
from app.main import app
from app.transcribe import MockStream, TranscribeStream

PIECE = b"\0" * speech.PIECE
TICKET = "7.guess-me-not"


class FakeBackend(http.server.ThreadingHTTPServer):
    """표 하나만 알아보는 백엔드. busy만큼은 답 대신 503을 준다."""

    def __init__(self) -> None:
        super().__init__(("127.0.0.1", 0), self.Handler)
        self.live = True
        self.ticket = TICKET
        self.busy = 0
        self.checks = 0
        self.listening: list[bool] = []
        self.tries: list[dict] = []
        self.lines: list[dict] = []
        threading.Thread(target=self.serve_forever, args=(0.01,), daemon=True).start()

    class Handler(http.server.BaseHTTPRequestHandler):
        server: "FakeBackend"

        def do_POST(self) -> None:
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            here = self.server
            status = 200
            if body["ticket"] != here.ticket:
                status = 401
            elif not here.live:
                status = 409
            if self.path == "/internal/speech/check":
                here.checks += 1
                here.listening.append(body["listening"])
            else:
                here.tries.append(body)
                if here.busy:
                    here.busy -= 1
                    status = 503
                elif status == 200:
                    here.lines.append(body)
            answer = json.dumps({"success": status == 200, "data": {"broadcastId": 7}}).encode()
            self.send_response(status)
            self.send_header("Content-Length", str(len(answer)))
            self.end_headers()
            self.wfile.write(answer)

        def log_message(self, *args: object) -> None: ...


class CountedStream(MockStream):
    """열고 닫은 수를 센다. 진짜 AWS 대신이다."""

    opened = 0
    closed = 0

    def __init__(self) -> None:
        super().__init__()
        CountedStream.opened += 1

    async def close(self) -> None:
        CountedStream.closed += 1
        await super().close()


class SpeechTest(unittest.IsolatedAsyncioTestCase):
    """서버를 실제로 켜고 브라우저처럼 /stt-ws에 잇는다."""

    async def asyncSetUp(self) -> None:
        self.backend = FakeBackend()
        self.addCleanup(self.backend.server_close)
        self.addCleanup(self.backend.shutdown)
        CountedStream.opened = CountedStream.closed = 0
        env = {
            "BACKEND_URL": f"http://127.0.0.1:{self.backend.server_port}",
            "STT_MODE": "mock",
            "STT_DAILY_HOURS": "5",
        }
        for change in (
            patch.dict(os.environ, env),
            patch.dict(speech.OPEN, {"mock": CountedStream.open}),
            patch.object(speech, "limit", speech.DailyLimit()),
            patch.object(speech, "RETRY_AFTER_S", (0.01, 0.01, 0.01)),
        ):
            change.start()
            self.addCleanup(change.stop)
        self.server = uvicorn.Server(uvicorn.Config(app, port=0, log_config=None))
        running = asyncio.create_task(self.server.serve())
        while not self.server.started:
            await asyncio.sleep(0.01)
        self.port = self.server.servers[0].sockets[0].getsockname()[1]

        async def stop() -> None:
            self.server.should_exit = True
            await running

        self.addAsyncCleanup(stop)

    def dial(self) -> connect:
        return connect(f"ws://127.0.0.1:{self.port}/stt-ws")

    @contextlib.asynccontextmanager
    async def talking(self, ticket: str = TICKET) -> Iterator:
        async with self.dial() as socket:
            await socket.send(json.dumps({"ticket": ticket}))
            self.assertEqual(json.loads(await socket.recv()), {"type": "ready"})
            yield socket

    async def close_code(self, socket) -> int:
        with self.assertRaises(ConnectionClosed) as closed:
            async with asyncio.timeout(3):
                await socket.recv()
        return closed.exception.rcvd.code

    async def until(self, done) -> None:
        async with asyncio.timeout(3):
            while not done():
                await asyncio.sleep(0.01)

    async def test_lines_reach_backend_once(self) -> None:
        """T-180 들은 말이 시각과 함께 한 번씩 닿는다. 화면이 떠나도 하던 말은 마저 간다."""
        started = time.time()
        async with self.talking() as socket:
            for _ in range(30):
                await socket.send(PIECE)
            await self.until(lambda: self.backend.lines)
            for _ in range(30):
                await socket.send(PIECE)
        await self.until(lambda: len(self.backend.lines) == 2 and CountedStream.closed)
        self.assertEqual([line["text"] for line in self.backend.lines], list(MockStream.SAYS[:2]))
        self.assertEqual(len({line["lineId"] for line in self.backend.lines}), 2)
        first = speech.dt.datetime.fromisoformat(self.backend.lines[0]["spokenAt"])
        self.assertAlmostEqual(first.timestamp(), started - 3, delta=1)

    async def test_resends_same_line(self) -> None:
        """T-180 백엔드가 잠깐 답하지 않으면 같은 번호로 다시 보낸다."""
        self.backend.busy = 2
        async with self.talking() as socket:
            for _ in range(30):
                await socket.send(PIECE)
            await self.until(lambda: self.backend.lines)
        self.assertEqual(len(self.backend.tries), 3)
        self.assertEqual(len({line["lineId"] for line in self.backend.tries}), 1)

    async def test_gives_up_and_tells(self) -> None:
        """T-184 백엔드에 끝내 보내지 못하면 연결을 닫아 화면이 알게 하고, 로그에 남긴다."""
        self.backend.busy = 100
        with self.assertLogs("uvicorn.error", logging.ERROR) as logs:
            async with self.talking() as socket:
                for _ in range(30):
                    await socket.send(PIECE)
                self.assertEqual(await self.close_code(socket), speech.LOST)
            await self.until(lambda: CountedStream.closed)
        self.assertEqual(len(self.backend.tries), 4)
        self.assertIn("broadcastId=7, 1줄", logs.output[0])

    async def test_notices_silent_transcribe(self) -> None:
        """T-184 받아쓰기가 이어진 채 답을 멈추면 화면에 알리고, 다시 이으면 듣는다."""

        async def silent(socket: ServerConnection) -> None:
            async for _ in socket:
                pass

        async with serve(silent, "127.0.0.1", 0) as aws:
            url = f"ws://127.0.0.1:{aws.sockets[0].getsockname()[1]}"
            with (
                patch.dict(speech.OPEN, {"mock": lambda: TranscribeStream.open(url)}),
                patch.object(transcribe, "SILENT_S", 0.05),
            ):
                async with self.talking() as socket:
                    await socket.send(PIECE)
                    self.assertEqual(await self.close_code(socket), speech.LOST)
        async with self.talking():
            pass

    async def test_refuses_without_ticket(self) -> None:
        """T-182 표가 없거나 틀리거나 방송이 끝났으면 받아쓰기를 열지 않는다."""
        for hello in ("", "{}", "[]", '{"ticket": 7}', b"\0" * 100):
            async with self.dial() as socket:
                await socket.send(hello)
                self.assertEqual(await self.close_code(socket), speech.WRONG, hello)
        self.assertEqual(self.backend.checks, 0)
        async with self.dial() as socket:
            await socket.send(json.dumps({"ticket": "7.wrong"}))
            self.assertEqual(await self.close_code(socket), speech.REPLACED)
        self.backend.live = False
        async with self.dial() as socket:
            await socket.send(json.dumps({"ticket": TICKET}))
            self.assertEqual(await self.close_code(socket), speech.REFUSED)
        with patch.object(speech, "HELLO_S", 0.05):
            async with self.dial() as socket:
                self.assertEqual(await self.close_code(socket), speech.WRONG)
        self.assertEqual((CountedStream.opened, self.backend.tries), (0, []))

    async def test_tells_backend_only_while_listening(self) -> None:
        """T-225-10 받아쓰기를 연 뒤에만 듣고 있다고 알리고, 화면이 떠나면 더 알리지 않는다."""
        with patch.object(speech, "CHECK_EVERY_S", 0.05):
            async with self.talking():
                await self.until(lambda: len(self.backend.listening) >= 4)
            await self.until(lambda: not speech.listening)
            told = list(self.backend.listening)
            await asyncio.sleep(0.2)
        self.assertEqual(self.backend.listening, told)
        self.assertEqual(told, [False] + [True] * (len(told) - 1))

    async def test_does_not_tell_listening_when_stream_fails(self) -> None:
        """T-225-10 받아쓰기를 열지 못했으면 듣고 있다고 알리지 않는다."""

        async def broken() -> MockStream:
            raise ConnectionError

        with patch.dict(speech.OPEN, {"mock": broken}):
            async with self.dial() as socket:
                await socket.send(json.dumps({"ticket": TICKET}))
                self.assertEqual(await self.close_code(socket), speech.LOST)
        self.assertEqual(self.backend.listening, [False])

    async def test_stops_when_broadcast_ends(self) -> None:
        """T-183 방송이 끝난 것을 알면 소리가 계속 와도 받아쓰기를 닫는다."""
        with patch.object(speech, "CHECK_EVERY_S", 0.05):
            async with self.talking() as socket:
                self.backend.live = False
                self.assertEqual(await self.close_code(socket), speech.REFUSED)
            await self.until(lambda: CountedStream.closed)

    async def test_stops_when_page_leaves(self) -> None:
        """T-183 화면을 닫거나 소리가 오지 않으면 받아쓰기를 닫는다."""
        async with self.talking():
            pass
        await self.until(lambda: CountedStream.closed == 1)
        with patch.object(speech, "SILENT_S", 0.05):
            async with self.talking() as socket:
                self.assertEqual(await self.close_code(socket), speech.LOST)
            await self.until(lambda: CountedStream.closed == 2)

    async def test_daily_limit(self) -> None:
        """T-183 하루에 들을 시간을 다 쓰면 받아쓰기를 닫고, 다시 이어도 듣지 않는다."""
        os.environ["STT_DAILY_HOURS"] = str(16 / 3600)
        async with self.talking() as socket:
            for _ in range(165):
                await socket.send(PIECE)
            self.assertEqual(await self.close_code(socket), speech.SPENT)
        await self.until(lambda: CountedStream.closed)
        async with self.dial() as socket:
            await socket.send(json.dumps({"ticket": TICKET}))
            self.assertEqual(await self.close_code(socket), speech.SPENT)
        self.assertEqual(CountedStream.opened, 1)

    async def test_failed_open_costs_nothing(self) -> None:
        """T-183 받아쓰기를 열지 못한 것은 세지 않고, 열린 뒤에 끊긴 것은 15초로 센다."""
        os.environ["STT_DAILY_HOURS"] = str(16 / 3600)
        broken = unittest.mock.AsyncMock(side_effect=ConnectionError)
        with patch.dict(speech.OPEN, {"mock": broken}):
            for _ in range(5):
                async with self.dial() as socket:
                    await socket.send(json.dumps({"ticket": TICKET}))
                    self.assertEqual(await self.close_code(socket), speech.LOST)
        self.assertEqual(broken.await_count, 5)
        async with self.talking():
            pass
        await self.until(lambda: CountedStream.closed)
        async with self.dial() as socket:
            await socket.send(json.dumps({"ticket": TICKET}))
            self.assertEqual(await self.close_code(socket), speech.SPENT)

    async def test_one_connection_per_broadcast(self) -> None:
        """T-183 새 창에서 이으면 앞의 연결을 닫고 새 연결만 듣는다."""
        async with self.talking() as old, self.talking() as new:
            self.assertEqual(await self.close_code(old), speech.REPLACED)
            for _ in range(30):
                await new.send(PIECE)
            await self.until(lambda: self.backend.lines)
        self.assertEqual(len(self.backend.lines), 1)

    async def test_old_ticket_is_not_retried(self) -> None:
        """T-183 다른 창이 새 표를 받으면 앞의 창에는 다시 잇지 말라고 알린다."""
        async with self.talking() as socket:
            self.backend.ticket = "7.newer"
            for _ in range(30):
                await socket.send(PIECE)
            self.assertEqual(await self.close_code(socket), speech.REPLACED)
        self.assertEqual(self.backend.lines, [])

    async def test_wrong_sound(self) -> None:
        """T-182 약속한 크기의 소리가 아니면 끊는다."""
        for piece in (b"\0" * 100, b"\0" * 6400, "글자"):
            async with self.talking() as socket:
                await socket.send(piece)
                self.assertEqual(await self.close_code(socket), speech.WRONG)

    async def test_off_by_default(self) -> None:
        """T-185 STT_MODE를 정하지 않으면 표가 맞아도 듣지 않는다."""
        for mode in ("", "off", "AWS"):
            os.environ["STT_MODE"] = mode
            async with self.dial() as socket:
                await socket.send(json.dumps({"ticket": TICKET}))
                self.assertEqual(await self.close_code(socket), speech.LOST)
        self.assertEqual((CountedStream.opened, self.backend.checks), (0, 0))

    async def test_logs_no_words(self) -> None:
        """T-225-1 말한 글자, 표, 키가 로그에 없다. 실패할 때도 같다."""
        with self.assertLogs(level=logging.INFO) as logs:
            async with self.talking() as socket:
                for _ in range(30):
                    await socket.send(PIECE)
                await self.until(lambda: self.backend.lines)
            broken = ConnectionError(f"wss://aws?X-Amz-Security-Token=secret {TICKET}")
            with patch.dict(speech.OPEN, {"mock": unittest.mock.AsyncMock(side_effect=broken)}):
                async with self.dial() as socket:
                    await socket.send(json.dumps({"ticket": TICKET}))
                    self.assertEqual(await self.close_code(socket), speech.LOST)
            await self.until(lambda: any("줄" in line for line in logs.output))
        ours = [r.getMessage() for r in logs.records if r.name == "uvicorn.error"]
        self.assertTrue(any("broadcastId=7" in line for line in ours))
        for secret in (*MockStream.SAYS, TICKET, "secret", "wss://"):
            for line in ours:
                self.assertNotIn(secret, line)


if __name__ == "__main__":
    unittest.main()
