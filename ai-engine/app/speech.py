"""쇼호스트의 말소리를 받아 글자로 바꾸고 백엔드에 보낸다 (R-706). 약속은 docs/api.md 7장에 있다."""

import asyncio
import datetime as dt
import http.client
import json
import logging
import os
import time
import urllib.error
import urllib.request
import uuid
from collections.abc import Coroutine
from contextlib import suppress
from typing import Any

from fastapi import APIRouter, WebSocket, WebSocketDisconnect

from app.transcribe import BYTES_PER_S, SILENT_S, Line, Lines, MockStream, Stream, TranscribeStream

log = logging.getLogger("uvicorn.error")

# STT_MODE. 여기에 없는 값은 모두 꺼짐이다.
OPEN = {"mock": MockStream.open, "aws": TranscribeStream.open}

HELLO_S = 5.0
PIECE = BYTES_PER_S // 10  # 화면은 0.1초씩 보낸다
# 백엔드는 이 물음이 10초 동안 없으면 아무도 듣지 않는 것으로 본다.
CHECK_EVERY_S = 5.0
TAIL_S = 5.0
RETRY_AFTER_S = (0.5, 1.0, 2.0)
BACKEND_TIMEOUT_S = 3.0
KST = dt.timezone(dt.timedelta(hours=9))

# 웹소켓을 닫는 까닭. 화면(useSpeech.ts)이 이 번호를 보고 다시 이을지 정한다.
DONE, WRONG, LOST = 1000, 1008, 1011
REFUSED, SPENT, REPLACED = 4001, 4002, 4003


class Refused(Exception):
    """백엔드가 표를 받아 주지 않는다. 값은 화면에 알릴 번호다."""


class Backend:
    """백엔드의 내부 주소를 부른다. 글자와 표는 로그에 남기지 않는다."""

    async def check(self, ticket: str, listening: bool = False) -> int:
        """이 표로 말하는 방송의 번호. listening은 받아쓰기를 열어 지금 듣고 있는가."""
        body = {"ticket": ticket, "listening": listening}
        return (await self._post("check", body))["broadcastId"]

    async def send(self, ticket: str, spoken_at: dt.datetime, text: str) -> None:
        line = {
            "ticket": ticket,
            # 답을 못 받아 다시 보낸 줄을 백엔드가 알아보게 한다.
            "lineId": str(uuid.uuid4()),
            "spokenAt": spoken_at.isoformat(),
            "text": text,
        }
        await self._post("lines", line)

    async def _post(self, path: str, body: dict[str, str | bool]) -> Any:
        for wait in (*RETRY_AFTER_S, None):
            try:
                return await asyncio.to_thread(self._post_once, path, body)
            except urllib.error.HTTPError as error:
                error.close()
                if error.code < 500:
                    # 표가 옛것이면 다른 창이 새로 받은 것이다. 두 창이 서로 빼앗지 않게 한다.
                    raise Refused(REPLACED if error.code == 401 else REFUSED) from None
            except (OSError, http.client.HTTPException, ValueError, KeyError):
                # 꺼졌거나, 늦거나, 백엔드가 아닌 곳이 답했다.
                pass
            if wait is None:
                raise ConnectionError("백엔드에 닿지 않는다")
            await asyncio.sleep(wait)

    def _post_once(self, path: str, body: dict[str, str | bool]) -> Any:
        request = urllib.request.Request(
            f"{os.environ.get('BACKEND_URL', '')}/internal/speech/{path}",
            json.dumps(body).encode(),
            {"Content-Type": "application/json"},
        )
        with urllib.request.urlopen(request, timeout=BACKEND_TIMEOUT_S) as answer:
            return json.load(answer)["data"]


class DailyLimit:
    """하루에 듣는 시간의 상한. 모든 방송을 합쳐 세고, 한국 시간 0시에 처음으로 돌아간다.

    메모리에서 세므로 서버를 다시 켜면 처음부터 센다. AI 서버를 늘리면 서버마다 따로 센다.
    """

    # AWS는 연결 하나에 적어도 15초의 요금을 받는다.
    LEAST_S = 15.0

    def __init__(self) -> None:
        self._day = dt.date.min
        self._used_s = 0.0

    def take(self, seconds: float) -> bool:
        """더 들어도 되면 그만큼 쓴 것으로 적는다."""
        today = dt.datetime.now(KST).date()
        if today != self._day:
            self._day, self._used_s = today, 0.0
        if self._used_s + seconds > float(os.environ.get("STT_DAILY_HOURS") or 5) * 3600:
            return False
        self._used_s += seconds
        return True

    def give_back(self, seconds: float) -> None:
        """듣지 못했으면 적은 것을 되돌린다."""
        self._used_s = max(0.0, self._used_s - seconds)


class Listening:
    """방송 하나의 소리를 듣는 연결 하나."""

    def __init__(self, socket: WebSocket, ticket: str, broadcast_id: int) -> None:
        self.broadcast_id = broadcast_id
        self.replaced = asyncio.Event()
        self._socket = socket
        self._ticket = ticket
        self._heard_s = 0.0
        self._heard_at = dt.datetime.now(dt.UTC)
        self._sent = 0
        self._lines = Lines()
        self._waiting: asyncio.Queue[tuple[dt.datetime, str] | None] = asyncio.Queue()

    async def run(self, stream: Stream) -> None:
        """하나라도 끝나면 멈춘다. 멈추기 전에 들은 말은 마저 보낸다."""
        hearing, reading, sending, checking, replacing = tasks = [
            asyncio.create_task(self._why_ended(work))
            for work in (
                self._hear(stream),
                self._read(stream),
                self._send(),
                self._check(),
                self._wait_replaced(),
            )
        ]
        code = LOST
        try:
            ended, _ = await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
            code = ended.pop().result()
            for task in (hearing, checking, replacing):
                task.cancel()
            await _close(self._socket, code)
            if code not in (REFUSED, REPLACED) and not reading.done() and not sending.done():
                async with asyncio.timeout(TAIL_S):
                    await stream.finish()
                    await reading
                    self._waiting.put_nowait(None)
                    await sending
        finally:
            for task in tasks:
                task.cancel()
            log.info(
                "말 듣기를 마침: broadcastId=%d, code=%d, %.0f초, %d줄",
                self.broadcast_id,
                code,
                self._heard_s,
                self._sent,
            )

    async def _why_ended(self, work: Coroutine[Any, Any, int]) -> int:
        try:
            return await work
        except Refused as refused:
            return refused.args[0]
        except Exception as error:
            # 오류의 글에는 들은 말이나 서명한 주소가 들어 있을 수 있어 종류만 적는다.
            log.warning("말 듣기가 끊김: broadcastId=%d, %s", self.broadcast_id, _kind(error))
            return LOST

    async def _hear(self, stream: Stream) -> int:
        while True:
            message = await asyncio.wait_for(self._socket.receive(), SILENT_S)
            if message["type"] == "websocket.disconnect":
                return DONE
            pcm = message.get("bytes") or b""
            if len(pcm) != PIECE:
                return WRONG
            if self._heard_s >= DailyLimit.LEAST_S and not limit.take(PIECE / BYTES_PER_S):
                return SPENT
            self._heard_s += PIECE / BYTES_PER_S
            self._heard_at = dt.datetime.now(dt.UTC)
            await asyncio.wait_for(stream.send(pcm), SILENT_S)
            self._put(self._lines.tick(self._heard_s))

    async def _read(self, stream: Stream) -> int:
        async for result in stream.results():
            self._put(self._lines.update(result))
        return LOST

    def _put(self, lines: list[Line]) -> None:
        for line in lines:
            ago = dt.timedelta(seconds=self._heard_s - line.start_s)
            self._waiting.put_nowait((self._heard_at - ago, line.text))

    async def _send(self) -> int:
        while (line := await self._waiting.get()) is not None:
            started = time.monotonic()
            try:
                await backend.send(self._ticket, *line)
            except ConnectionError:
                log.error(
                    "들은 말을 백엔드에 보내지 못함: broadcastId=%d, %d줄, %.1f초 동안 시도",
                    self.broadcast_id,
                    self._waiting.qsize() + 1,
                    time.monotonic() - started,
                )
                raise
            self._sent += 1
        return DONE

    async def _check(self) -> int:
        while True:
            await backend.check(self._ticket, listening=True)
            await asyncio.sleep(CHECK_EVERY_S)

    async def _wait_replaced(self) -> int:
        await self.replaced.wait()
        return REPLACED


backend = Backend()
limit = DailyLimit()
listening: dict[int, Listening] = {}
router = APIRouter()


@router.websocket("/stt-ws")
async def stt_ws(socket: WebSocket) -> None:
    await socket.accept()
    try:
        ticket = await _read_ticket(socket)
        if ticket is None:
            return await _close(socket, WRONG)
        open_stream = OPEN.get(os.environ.get("STT_MODE", ""))
        if open_stream is None:
            log.warning("STT_MODE가 꺼져 있어 듣지 않음")
            return await _close(socket, LOST)
        broadcast_id = await backend.check(ticket)
    except Refused as refused:
        return await _close(socket, refused.args[0])
    except ConnectionError as error:
        log.warning("표를 확인하지 못함: %s", error)
        return await _close(socket, LOST)
    if not limit.take(DailyLimit.LEAST_S):
        log.warning("오늘 들을 시간을 다 씀: broadcastId=%d", broadcast_id)
        return await _close(socket, SPENT)

    # 방송마다 한 연결만 듣는다. 새 창에서 이으면 앞의 연결을 닫는다.
    mine = Listening(socket, ticket, broadcast_id)
    if before := listening.get(broadcast_id):
        before.replaced.set()
    listening[broadcast_id] = mine
    stream = None
    try:
        stream = await open_stream()
        await socket.send_json({"type": "ready"})
        await mine.run(stream)
    except Exception as error:
        log.warning("말 듣기를 마치지 못함: broadcastId=%d, %s", broadcast_id, _kind(error))
        await _close(socket, LOST)
    finally:
        if stream:
            await stream.close()
        else:
            # 열지 못한 연결은 요금이 없다. 세면 AWS가 오래 답하지 않은 날 상한이 헛되이 닳는다.
            limit.give_back(DailyLimit.LEAST_S)
        if listening.get(broadcast_id) is mine:
            del listening[broadcast_id]


async def _read_ticket(socket: WebSocket) -> str | None:
    """첫 메시지 {"ticket": "..."}. 늦거나 모양이 다르면 None."""
    try:
        message = await asyncio.wait_for(socket.receive(), HELLO_S)
        ticket = json.loads(message.get("text") or "")["ticket"]
    except (TimeoutError, ValueError, KeyError, TypeError):
        return None
    return ticket if isinstance(ticket, str) and ticket else None


def _kind(error: Exception) -> str:
    """AWS가 연결을 거절했으면 그 번호까지. 403은 권한이 없거나 키가 만료된 것이다."""
    status = getattr(getattr(error, "response", None), "status_code", "")
    return f"{type(error).__name__} {status}".strip()


async def _close(socket: WebSocket, code: int) -> None:
    # 상대가 먼저 떠났으면 닫을 것이 없다.
    with suppress(RuntimeError, WebSocketDisconnect):
        await socket.close(code)
