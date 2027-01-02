"""방송 하나를 실제 시계로 돌린다.

말하는 동안 다음 말을 AI에게 미리 묻고, 채팅 정리는 따로 나란히 묻는다. 어느 쪽도 다른 쪽을 기다리지 않는다.
무엇을 말할지는 core의 Show가 정한다. 여기는 때를 맞추고, AI와 목소리를 부르고, 끊는 일만 한다.
"""

import asyncio
import random
import time
from collections.abc import Awaitable, Callable
from typing import Any, Protocol

from app.host.answer import read_bot, read_host
from app.host.compat import Obj, to, total
from app.host.core import N, Show

# 묻는 쪽("host"는 솔이, "bot"은 관리봇)과 글을 받아 답을 돌려준다. 물릴 때는 하던 일이 취소된다.
Ask = Callable[[str, str], Awaitable[str]]


class Voice(Protocol):
    """소리를 만들고 트는 쪽. 어떤 목소리로 만드는지는 여기서 모른다."""

    def play(
        self,
        text: str,
        started: Callable[[float], None],
        ended: Callable[[], None],
        failed: Callable[[], None],
        energy: float,
    ) -> None:
        """소리가 나기 시작하면 started(길이 초), 끝나면 ended, 못 내면 failed를 부른다."""

    def ready(self, texts: list[str]) -> None:
        """곧 할 말들. 앞에 있는 것부터 미리 만든다."""

    def rush(self, texts: list[str]) -> None:
        """끊고 바로 할 말들. 만들던 것보다 먼저 만든다."""

    def made(self, texts: list[str]) -> bool:
        """이 글들의 소리가 모두 만들어져 있는지."""

    def stop(self) -> None: ...


class Watcher:
    """방송에서 일어난 일을 듣는 쪽. 필요한 것만 고쳐 쓴다."""

    def air(self) -> None:
        """첫 이야기의 소리까지 준비되어 방송이 켜졌다."""

    def line(self, line: Obj) -> None:
        """한 문장이 들리기 시작했다. 자막, 표정, 상품을 이때 바꾼다."""

    def cut(self, line: Obj) -> None:
        """하던 문장을 끊었다. 소리도 지금 멈춰야 한다."""

    def rest(self, rest: Obj) -> None:
        """한 이야기를 마치고 쉰다."""

    def idle(self) -> None:
        """할 말이 없다."""

    def change(self) -> None:
        """방송 기록이 바뀌었다."""

    def calm(self) -> None:
        """AI가 다시 답한다."""

    def error(self, code: str, running: bool) -> None:
        """AI나 목소리가 안 된다. running이 False면 방송도 멈췄다."""

    def end(self) -> None:
        """방송이 끝나 브리핑을 낼 수 있다."""


def _mean(old: float, x: float) -> float:
    return old * 0.6 + x * 0.4 if old else x


class Live:
    """켜져 있는 방송 하나. 모든 부름은 같은 이벤트 루프에서 한다."""

    def __init__(
        self,
        materials: Obj,
        minutes: float,
        ask: Ask,
        on: Watcher,
        seed: int | None = None,
        crowd: list[Obj] | None = None,
        clock: Callable[[], float] = lambda: time.monotonic() * 1000,
    ) -> None:
        """crowd는 시험할 때 쓰는 지어낸 손님들, seed는 같은 순서로 다시 낼 때 쓰는 수, clock은 1000분의 1초 단위."""
        # 말의 빠르기와 AI가 답하는 시간은 방송마다 다르게 잰다. N은 하나라서 판단하기 전마다 이 방송의 값으로 바꾼다.
        self.pace = (6.4, 2.5, 2.5)
        self.wear()
        self.show = Show(
            materials, Obj(minutes=minutes, live=True, seed=seed or 1 + random.randrange(10**6))
        )
        self.fixed = self.show.fixed()
        self.ask, self.on, self.clock = ask, on, clock
        self.crowd = [e for e in crowd or [] if e.t < self.show.end - 12]
        self.t: float = 0
        self.last: float = 0
        self.line: Obj | None = None
        self.quiet_from: float = 0
        self.took = {"bot": 0.0, "host": 0.0}
        self.count = {"bot": 0, "host": 0}
        self.busy = {"bot": False, "host": False}
        self.id = 0
        self.over = False
        self.fails = 0
        self.hold: float = 0
        self.still: float = 0  # 이때까지 쉰다
        self.inner = False  # 한 이야기 안에서 문장 사이를 띄우는 중인지
        self.mute: float = 0  # 말을 끊고 이때까지는 무슨 일이 있어도 멈춰 있는다
        self.leaving = False  # 하던 문장까지만 하고 멈출지
        self.aired = False  # 첫 이야기가 준비되어 방송이 켜졌는지
        self.warm = False  # 목소리가 켜져서 소리가 나기 시작했는지
        self.lag = 1.5  # 미리 만들어 두지 못한 말을 시켰을 때 소리가 나기까지 요즘 걸리는 시간
        self.waiting = False
        self.voice: Voice | None = None
        self.running = False
        self.wrote: float | None = None
        self.readied: float = 0
        self.sorting: float = 0
        self.asked: float = 0
        self.writing: asyncio.Task | None = None
        self.jobs: set[asyncio.Task] = set()
        self.show.voiced = lambda text: not self.warm or self.made([text])

    def wear(self) -> None:
        N.cps, N.took, N.ai = self.pace

    def _spawn(self, job: Any) -> asyncio.Task:
        # 붙잡아 두지 않으면 도는 중에 치워질 수 있다.
        task = asyncio.get_running_loop().create_task(job)
        self.jobs.add(task)
        task.add_done_callback(self.jobs.discard)
        return task

    async def run(self, voice: Voice | None, every: float = 0.12) -> None:
        """켜서 끝날 때까지 돌린다. 멈춘 동안에도 돌아오지 않는다."""
        self.play(voice)
        while not self.over:
            await asyncio.sleep(every)
            if self.running:
                self.tick()
        while self.jobs:
            await asyncio.wait(self.jobs)

    def play(self, voice: Voice | None) -> None:
        if voice is not self.voice:
            self.warm = False
        self.voice = voice
        self.leaving = False
        self.fails = 0
        self.hold = 0
        self.last = self.clock()
        self.running = True
        self.tick()

    def pause(self) -> None:
        self.running = False
        if self.voice:
            self.voice.stop()
            if self.line:
                self.shown(self.line)
                self.line.until = self.t + 0.3

    def leave(self) -> None:
        """하던 문장까지만 말하고 멈춘다. 준비 중이면 준비는 마치되 켜지 않는다. play()로 이어 간다."""
        self.leaving = True

    def set_voice(self, voice: Voice | None) -> None:
        """목소리를 바꾸거나 끈다. 하던 문장은 글자 길이만큼의 시간으로 마저 센다."""
        if self.voice and voice is None:
            self.voice.stop()
        if voice is not self.voice:
            self.warm = False
        self.voice = voice
        if self.line:
            self.shown(self.line)
            self.line.until = max(self.t + 0.5, self.line.end)

    def made(self, texts: list[str]) -> bool:
        return self.voice is None or self.voice.made(texts)

    def push(self, event: Obj) -> None:
        """채팅, 들어옴, 주문, 남은 수, 할인, 사장님 말을 받는다. 받은 때는 방송 시계로 적는다."""
        self.wear()
        self.show.push(Obj(event, t=self.t))
        if event.type != "chat":
            self.ready()
        self.on.change()

    def finish(self) -> None:
        """하던 말을 마무리하고 24초 안에 끝낸다."""
        self.show.end = min(self.show.end, self.t + 24)
        self.crowd = []

    def tick(self) -> None:
        self.wear()
        now = self.clock()
        self.t += min(1.5, (now - self.last) / 1000)
        self.last = now
        if self.over or (not self.aired and not self.prepare()):
            return
        s = self.show.s
        heard = False
        while self.crowd and self.crowd[0].t <= self.t and s.lines:
            self.show.push(self.crowd.pop(0))
            heard = True
        if heard:
            self.on.change()
        # 값을 묻는 글은 AI를 기다리지 않는다. 잇달아 오는 글을 묶으려고 조금만 두었다가 답한다.
        if any(self.t - c.t > 1.5 for c in self.show.fresh()):
            keep = s.now
            s.now = self.t
            self.show.instant(self.show.fresh())
            s.now = keep
        if self.line and self.line.until is not None and self.t >= self.line.until:
            self.done()
        if self.voice and now - self.readied > 400:
            self.ready()
        self.break_in()
        if self.leaving and not self.line:
            self.pause()
            self.on.change()
            return
        self.sort()
        self.think()
        if not self.line:
            self.next()

    def prepare(self) -> bool:
        """첫 이야기의 글과 소리가 다 될 때까지는 방송을 켜지 않고 시계도 세워 둔다. 켜도 되면 True."""
        show = self.show
        now = self.clock()
        self.t = 0
        if show.s.job:
            show.turn_over()  # 첫 이야기를 받았으면 소리를 만드는 동안 다음 이야기도 부탁한다
        self.think()
        if not show.s.queue:
            return False
        if self.wrote is None:
            self.wrote = now
        # 목소리가 켜지는 데 걸리는 시간은 컴퓨터마다 다르다. 다 될 때까지 켜지 않고, 끝내 안 되면 알리고 자막으로 켠다.
        if not self.made([q.text for q in show.s.queue]):
            if now - self.readied > 1000:
                self.ready()  # 켜지는 동안 못 만든 것을 다시 시킨다
            if now - self.wrote < N.prep * 1000:
                return False
            self.set_voice(None)
            self.on.error("voice", self.running)
        if self.leaving:
            return False
        self.aired = True
        self.on.air()
        return True

    def rest(self) -> float:
        if self.line is None:
            return max(0, self.still - self.t)
        return max(0, (self.line.end if self.line.until is None else self.line.until) - self.t)

    def early(self) -> float:
        """다음 말의 소리가 아직이면 만드는 데 걸리는 만큼. 다 쉬고 나서 시키면 쉰 시간에 만드는 시간이 더해진다."""
        s = self.show.s
        coming = s.queue or (s.job.lines if s.job else [])
        return self.lag if self.warm and coming and not self.made([coming[0].text]) else 0

    def next(self) -> None:
        """다음 문장을 꺼내 말한다."""
        if self.t < self.mute:
            return
        # 한 이야기가 끝나면 쉰다. 답이 준비되거나 일이 생기면 일찍 말한다.
        if self.t < self.still - self.early():
            if self.inner:
                coming = self.show.pending(self.t)
                if coming is None or coming.how != "바로":
                    return
            elif not self.show.wake(self.t):
                return
        self.still = 0
        s = self.show.s
        line = self.show.say(self.t)
        if line is False:
            self.over = True
            self._spawn(self.end())
            return
        if not line:
            if not self.waiting:
                self.waiting = True
                self.quiet_from = self.t
                self.on.idle()
            if not s.lines or s.bye:
                return
            # 다 쉬었는데도 할 말이 없으면 미뤄 둔 이야기나 승인한 이야기를 꺼낸다.
            late = self.t - s.lines[-1].end
            if late > N.dead and (self.show.resume() or self.show.filler(self.t)):
                self.next()
            return
        self.waiting = False
        self.line = line
        if line.id is None:
            self.id += 1
            line.id = self.id
        # 방송 중에 켠 목소리는 첫 소리가 만들어질 때까지 자막으로 잇는다. 기다리면 그동안 방송이 멈춘 것처럼 보인다.
        made = self.made([line.text])
        if self.voice and (self.warm or made):
            self.warm = True
            self.speak(self.voice, line, made)
        else:
            self.shown(line)
            line.until = line.end
        self.ready()
        self.on.change()

    def speak(self, voice: Voice, line: Obj, made: bool) -> None:
        asked = self.clock()

        def started(sec: float) -> None:
            if not made:
                self.lag = min(4, _mean(self.lag, (self.clock() - asked) / 1000))
            if self.line is line:
                self.shown(line, sec)

        def ended() -> None:
            self.wear()
            if self.line is line:
                self.done()
            if self.running:
                self.tick()

        def failed() -> None:
            self.set_voice(None)
            self.on.error("voice", self.running)

        voice.play(line.text, started, ended, failed, line.energy)

    def break_in(self) -> None:
        """급한 일이 생겼으면 하던 문장을 끊는다. 한 박자 멈춘 뒤 next()가 그 일을 알린다."""
        line = self.line
        if not line or not line.shown or self.leaving:
            return
        if not self.show.breaking(line, self.t, line.end - self.t):
            return
        cutting = self.show.cutting(self.t)
        if not self.made(cutting.texts) and self.t - cutting.t < N.cutWait:
            self.voice.rush(cutting.texts)
            return
        if self.voice:
            self.voice.stop()
        self.show.break_off(line, self.t, (self.t - line.start) / (line.end - line.start))
        line.end = to(self.t, 2)
        self.line = None
        self.still = 0
        self.mute = self.t + self.show.cut_rest()
        self.on.cut(line)
        self.on.change()

    def shown(self, line: Obj, sec: float | None = None) -> None:
        """소리가 정말 나기 시작한 때에 자막을 바꾼다. sec은 소리의 길이."""
        if line.shown:
            return
        line.shown = True
        long = line.end - line.start if sec is None else sec
        line.start = to(self.t, 2)
        line.end = to(self.t + long, 2)
        self.on.line(line)

    def ready(self) -> None:
        """곧 할 말의 소리를 미리 만들어 두게 한다."""
        self.readied = self.clock()
        if self.voice:
            soon = [q.text for q in self.show.soon(self.t)[:6]]
            self.voice.ready([*soon, self.show.oops()] if self.aired else soon)

    def done(self) -> None:
        line = self.line
        if not line:
            return
        real = self.t - line.start
        if self.voice and real > 0.8:
            N.cps = min(9, max(4, _mean(N.cps, len(line.text) / real)))
            self.pace = (N.cps, *self.pace[1:])
        line.end = to(self.t, 2)
        self.line = None
        rest = self.show.breathe(self.t)
        self.inner = not rest
        self.still = self.t + (rest.sec if rest else self.show.gap(self.t))
        if rest and rest.sec > 1:
            self.on.rest(rest)

    def sort(self) -> None:
        """관리봇: 새 채팅이 오면 정리한다. 한 번에 하나만 부른다."""
        show = self.show
        wait = show.unread()
        if self.busy["bot"] or not wait or not self.running or self.clock() < self.hold:
            return
        if self.t - wait[0].t < 0.6 and len(wait) < 4:
            return  # 잇달아 오는 글을 한 번에 묶는다
        self.busy["bot"] = True
        self.sorting = self.clock()
        self._spawn(self.sorted(show.bot_turn(), self.sorting))

    async def sorted(self, prompt: str, since: float) -> None:
        show = self.show
        s = show.s
        answer = None
        try:
            answer = read_bot(await self.ask("bot", prompt))
            self.count["bot"] += 1
            self.took["bot"] = _mean(self.took["bot"], (self.clock() - since) / 1000)
        except Exception as e:
            self.fail(e)
        self.wear()
        keep = s.now
        s.now = self.t
        show.sort(answer)
        s.now = keep
        self.ready()
        s.calls.bot += 1
        self.busy["bot"] = False
        self.on.change()
        if self.over:
            show.sweep()
            self.on.change()

    def think(self) -> None:
        """솔이: 하던 말이 끝나기 전에 다음 말을 받아 둔다."""
        show = self.show
        took = self.took["host"] or 6
        if not self.running or self.clock() < self.hold:
            return
        if self.busy["host"]:
            # 이야기를 부탁한 지 얼마 안 됐거나 그 답이 너무 늦는데 물음이 오면, 그 부탁은 물리고 답부터 부탁한다.
            spent = (self.clock() - self.asked) / 1000
            if took * 0.6 < spent < took * 1.5 or not show.overtake(self.t):
                return
            if self.writing:
                self.writing.cancel()
            self.busy["host"] = False
        left = self.rest() + total(len(q.text) / N.cps for q in show.s.queue)
        # 마음을 털어놓은 글과 위험할지 모르는 글은 관리봇이 먼저 읽는다. 그동안 할 말이 남아 있을 때만 기다린다.
        if (
            self.busy["bot"]
            and left > took
            and any(show.pressing(c) for c in show.fresh())
            and self.clock() - self.sorting < 5000
        ):
            return
        N.took = max(2.5, took)
        N.ai = max(N.took, left - self.rest() - N.voice)
        self.pace = (N.cps, N.took, N.ai)
        # 하던 이야기가 끝나기 전에 다음 것을 부탁한다. 쉬는 시간까지 더해 한 번 고쳐 쓰게 해도 끊기지 않을 만큼이다.
        ahead = max(6, took * 2.2 - N.pause.이야기[0]) if self.aired else float("inf")
        prompt = show.want(self.t, self.rest(), ahead)
        if not prompt:
            return
        self.busy["host"] = True
        self.ready()
        self.asked = self.clock()
        self.writing = self._spawn(self.written(prompt))

    async def written(self, prompt: str | None) -> None:
        """답을 받아 살펴보고, 고쳐 쓰라고 할 것이 있으면 다시 묻는다. 물리면 여기서 취소된다."""
        show = self.show
        while prompt:
            self.asked = since = self.clock()
            try:
                answer = read_host(await self.ask("host", prompt))
            except Exception as e:
                self.wear()
                self.busy["host"] = False
                show.s.asking = None
                show.s.draft = None
                self.fail(e)
                return
            self.wear()
            self.count["host"] += 1
            if self.fails:
                self.on.calm()
            self.fails = 0
            self.took["host"] = _mean(self.took["host"], (self.clock() - since) / 1000)
            keep = show.s.now
            prompt = show.got(self.t, answer)
            show.s.now = keep
        self.busy["host"] = False
        self.ready()
        self.on.change()

    def fail(self, e: Exception) -> None:
        """못 부르면 잠깐 쉬었다가 다시 부른다. 허락이 없거나 잇달아 세 번 안 되면 멈추고 알린다."""
        code = getattr(e, "code", None) or "unknown"
        self.fails += 1
        self.hold = self.clock() + (8000 if code == "rate_limited" else 1500)
        if self.fails >= 3 or code == "not_granted":
            self.pause()
        self.on.error(code, self.running)

    async def end(self) -> None:
        """방송이 끝났다. 끝인사를 하는 동안 온 글까지 정리한 다음 브리핑을 낸다."""
        self.running = False
        self.on.change()
        if self.show.unread() and not self.busy["bot"]:
            try:
                answer = read_bot(await self.ask("bot", self.show.bot_turn()))
                self.count["bot"] += 1
                self.wear()
                if answer:
                    self.show.sort(answer)
            except Exception:  # 못 부르면 남은 글은 답하지 못한 것으로 남는다
                self.wear()
        self.wear()
        self.show.sweep()
        self.on.change()
        self.on.end()
