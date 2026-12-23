"""방송 하나의 처리: 음성 → Transcribe → 완성된 줄(발언)과 검사하지 못한 구간.

규칙 판정은 다음 PR에서 Broadcast._said에 잇는다.
방송마다 스레드, 자막, 한도를 따로 둔다. 로그에는 ID, 시간, 상태만 적고 자막은 적지 않는다.
"""

import datetime as dt
import logging
import queue
import threading
import time
from collections.abc import Callable
from dataclasses import dataclass
from typing import Annotated, NamedTuple

from pydantic import BaseModel, ConfigDict, Field

from .events import (
    AnalysisGap,
    Event,
    Text,
    Time,
    gap_event,
    position_ms,
    utc,
)
from .transcribe import NETWORK, STALLED, Engine, MockService, Service
from .usage import Usage

log = logging.getLogger(__name__)

QUIET_S = 3.0  # 이만큼 음성이 오지 않으면 Transcribe를 닫는다
KEEP_S = 300.0  # 이만큼 음성이 오지 않으면 방송이 끝난 것으로 본다
# Transcribe가 멈춘 뒤 다시 해 보기까지. 로그인, 권한, 한도는 금방 풀리지 않는다
RETRY_S, RETRY_LONG_S = 1.0, 30.0
FINISH_S = 5.0  # 방송이 끝났을 때 남은 자막을 기다리는 시간
STOP_S = 1.2  # 서버가 꺼질 때는 이만큼만 기다린다. Hub.close는 3초를 기다린다
AUDIO_LOST, STT_DISCONNECTED = "AUDIO_LOST", "STT_DISCONNECTED"  # events.GapReason


class Received(BaseModel):
    """받는 JSON. 계약의 변경 규칙대로 모르는 필드는 무시한다."""

    model_config = ConfigDict(extra="ignore", strict=True)


class Hello(Received):
    """음성 연결의 첫 메시지."""

    broadcastId: Text
    sessionId: Text
    capturedAt: Time
    token: Annotated[str, Field(min_length=1, max_length=256, repr=False)]  # 1회용 티켓


class Line(NamedTuple):
    """완성된 줄 하나(발언)."""

    id: int  # 방송의 첫 소리부터 발언 시작까지의 밀리초
    start: float
    end: float
    text: str


@dataclass
class Parts:
    """모든 방송이 함께 쓰는 것."""

    usage: Usage
    send: Callable[[Event], None]


class Rest(NamedTuple):
    """끝난 방송이 멈춘 곳. 같은 세션이 다시 이으면 여기서부터가 빠진 구간이다."""

    pos: float  # 소리 위치(초)
    at: float | None  # 그때의 monotonic 시각. end로 끝났으면 None: 그 뒤는 방송이 아니다


class Stream(Engine):
    """검사하지 못한 구간을 이유와 함께 모은다."""

    def __init__(self, service: Service | MockService, usage: Usage) -> None:
        super().__init__(service, usage)
        self.missed: list[tuple[float, float, str]] = []  # 아직 알리지 않은 (시작, 끝, 이유)
        self.why = STT_DISCONNECTED
        self.told = 0.0  # 앞서 끝난 방송이 여기까지 알렸다

    def skip_to(self, pos: float) -> None:
        """소리가 빠졌다. 새 연결로 이어야 그 뒤 자막의 시각이 밀리지 않는다."""
        with self.lock:
            lost, self.lost = self.lost, None
            if lost:  # 소리가 빠지기 전에 받아쓰기도 끊겼다: 구간이 겹치지 않게 먼저 닫는다
                self._lost_gap(self.pos)
            self.pause()
            self.why = AUDIO_LOST
            try:
                self._gap(self.pos, pos)
            finally:
                self.why = STT_DISCONNECTED
            self.pos = pos

    def _gap(self, s: float, e: float) -> None:
        with self.lock:
            super()._gap(s, e)
            s = max(s, self.told)
            if e - s <= 1e-6:
                return
            out: list[tuple[float, float, str]] = []
            for a, b, why in sorted([*self.missed, (s, e, self.why)]):
                if out and why == out[-1][2] and a - out[-1][1] <= 1e-6:
                    out[-1] = (out[-1][0], max(out[-1][1], b), why)
                else:
                    out.append((a, b, why))
            self.missed = out

    def cut(self) -> bool:
        """받아쓰기가 끊긴 뒤 아직 돌아오지 않았다. 새 연결이 말을 받아 적어야 돌아온 것이다."""
        with self.lock:
            back = self.conn is not None and self.heard_at >= self.opened
            return bool(self.missed) and self.missed[-1][2] == STT_DISCONNECTED and not back

    def finished(self, ended: bool) -> list[tuple[float, float, str]]:
        """끝난 구간을 꺼낸다. 받아쓰기가 돌아오지 않은 마지막 구간은 더 길어질 수 있어 남긴다."""
        with self.lock:
            keep = 1 if self.cut() and not ended else 0
            n = len(self.missed) - keep
            out, self.missed = self.missed[:n], self.missed[n:]
            return out


class Broadcast:
    def __init__(
        self,
        hello: Hello,
        stt: Service | MockService,
        parts: Parts,
        on_done: Callable[["Broadcast"], None] = lambda b: None,
        rest: Rest | None = None,
    ) -> None:
        """rest: 같은 세션이 앞서 멈춘 곳. 그 뒤 첫 소리나 끝난 때까지도 빠진 구간이다."""
        self.id, self.session = hello.broadcastId, hello.sessionId
        self.captured_at, self.parts, self.on_done = hello.capturedAt, parts, on_done
        self.first = dt.datetime.fromisoformat(hello.capturedAt)
        self.stream = Stream(stt, parts.usage)
        self.inbox: queue.SimpleQueue[tuple[int, bytes] | None] = queue.SimpleQueue()
        self.stopped = False  # 서버가 꺼진다
        self.gate = threading.Lock()  # inbox에 넣는 것과 ended를 함께 바꾼다
        self.ended = False  # 끝났거나 끝나기로 했다. 소리를 더 받지 않는다
        self.silent_end = False  # 소리가 오래 오지 않아 끝났다
        self.rest = rest  # 끝나면 이 방송이 멈춘 곳으로 바뀐다
        if rest:
            self.stream.pos = self.stream.told = rest.pos
        # 음성
        self.next: int | None = None  # 다음 순번
        self.heard, self.flowing, self.retry_at = time.monotonic(), True, 0.0
        # 자막
        self.last: int | None = None
        self.told_mode = ""
        self.thread = threading.Thread(target=self._run, daemon=True)
        self.thread.start()

    # 밖에서 부르는 것 ----------------------------------------------------------------------
    def feed(self, seq: int, pcm: bytes) -> bool:
        """받지 않았으면 False. 받은 소리는 모두 처리한다."""
        with self.gate:
            if not self.ended:
                self.inbox.put((seq, pcm))
            return not self.ended

    def end(self) -> None:
        with self.gate:
            self.ended = True
            self.inbox.put(None)

    def stop(self) -> None:
        """서버가 꺼진다."""
        self.stopped = True
        self.end()

    def mode(self) -> str:
        """헬스와 로그에만 쓴다. 계약에 값이 없어 백엔드로 보내지 않는다."""
        if self.stream.error or self.stream.cut() or not self.flowing:
            return "NOT_ANALYZING"
        return "TRANSCRIBING"

    # 음성 ---------------------------------------------------------------------------------
    def _run(self) -> None:
        try:
            while not self._step():
                pass
            self._finish()
        except Exception as e:
            log.error("방송을 마무리하다가 난 오류: %r %s", self.session, type(e).__name__)
        finally:
            self.parts.usage.flush()
            self.on_done(self)
            log.info("방송 끝: %r%s", self.session, " (서버 종료)" if self.stopped else "")

    def _finish(self) -> None:
        """남은 자막과 검사하지 못한 구간을 낸다. 하나가 실패해도 나머지는 나가야 한다."""
        now = time.monotonic()
        steps = [
            lambda: self.stream.finish(STOP_S if self.stopped else FINISH_S),
            self._lines,
            lambda: self._report(now),
        ]
        for step in steps:
            try:
                step()
            except Exception as e:
                log.error("방송을 마무리하다가 난 오류: %r %s", self.session, type(e).__name__)

    def _step(self) -> bool:
        """0.1초마다 한 번. 끝났으면 True."""
        try:
            item, quiet = self.inbox.get(timeout=0.1), 0.0
        except queue.Empty:
            item, quiet = (), time.monotonic() - self.heard
        if item is None or quiet > KEEP_S and self._silent():
            return True
        try:
            if item:
                self._piece(*item)
            elif quiet > QUIET_S and self.flowing:
                self.flowing = False
                self.stream.pause()
            self._listen()
            self._lines()
            self._report()
        except Exception as e:
            # 오류 글에는 자막이 들어 있을 수 있어 종류만 적는다. 다음 음성은 계속 처리한다
            log.error("음성을 처리하다가 난 오류: %r %s", self.session, type(e).__name__)
        if (mode := self.mode()) != self.told_mode:
            self.told_mode = mode
            log.info("상태: %r %s", self.session, mode)
        return False

    def _silent(self) -> bool:
        """소리가 오래 오지 않아 끝낸다. 그 순간 소리가 왔으면 끝내지 않는다."""
        with self.gate:
            if not self.inbox.empty():
                return False
            self.ended = self.silent_end = True
            return True

    def _piece(self, seq: int, pcm: bytes) -> None:
        self.heard = time.monotonic()
        pos = seq / 10
        if self.next is None and self.rest and pos > self.rest.pos:
            self.stream.skip_to(pos)
        if self.next is not None and seq < self.next:
            return  # 겹친 소리
        if self.next is not None and seq > self.next:
            self.stream.skip_to(pos)
        self.next, self.flowing = seq + 1, True
        self.stream.pos = pos
        self.stream.append(pcm)

    def _listen(self) -> None:
        s = self.stream
        if s.q:
            if s.error and time.monotonic() >= self.retry_at:
                s.error = ""
            if s.heard_at >= s.opened:
                # Engine은 한 번만 다시 잇지만 서버는 받아쓰다가 끊길 때마다 바로 잇는다.
                # 결과 없이 또 끊기면 pump가 멈추고, 아래에서 쉬었다가 다시 잇는다
                s.reconnects = 0
        was = s.error
        s.pump(s.pos)
        if s.error and not was:
            wait = RETRY_S if s.error in (NETWORK, STALLED) else RETRY_LONG_S
            self.retry_at = time.monotonic() + wait
            log.warning("Transcribe가 멈췄다: %r %s", self.session, s.error)
        if not self.flowing and not s.closing:
            s.lines.flush()

    # 발언 ---------------------------------------------------------------------------------
    def _lines(self) -> None:
        for start, end, text in self.stream.lines.take():
            self.last = position_ms(start, self.last)
            self._said(Line(self.last, start, end, text))

    def _said(self, line: Line) -> None:
        """발언 하나가 완성됐다. 아직 판정하지 않으므로 번호와 말이 끝난 시각만 적는다."""
        utterance, spoken = f"utt-{self.id}-{line.id}", self._at(line.end)
        log.info("발언: %r %r spokenAt=%s %d자", self.session, utterance, spoken, len(line.text))

    # 검사하지 못한 구간 ----------------------------------------------------------------------
    def _at(self, pos: float) -> str:
        return utc(self.first + dt.timedelta(seconds=pos))

    def _report(self, now: float | None = None) -> None:
        """끝난 구간을 한 번씩 알린다. now: 방송이 끝난 때."""
        s, ended = self.stream, now is not None
        if ended:
            # 소리가 끊긴 채 끝났다. 끝난 시각까지가 빠진 구간이다
            if self.next is not None and not self.flowing:
                s.skip_to(s.pos + now - self.heard)
            elif self.next is None and self.rest and self.rest.at is not None:
                s.skip_to(self.rest.pos + now - self.rest.at)
            if self.next is not None or self.rest and self.rest.at is not None:
                self.rest = Rest(max(s.pos, s.told), now if self.silent_end else None)
        for start, end, why in s.finished(ended):
            a, b = self._at(start), self._at(end)
            if a >= b:  # 1ms보다 짧다
                continue
            log.info("검사하지 못한 구간: %r %s ~ %s %s", self.session, a, b, why)
            gap = AnalysisGap(
                broadcastSessionId=self.session, gapStartedAt=a, gapEndedAt=b, reason=why
            )
            self.parts.send(gap_event(self.id, gap))
