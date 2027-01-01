"""방송을 시계에 맞춰 돌리는 부분의 시험. 시계는 손으로 밀고, AI와 소리는 가짜다."""

import asyncio
import json
import unittest
from collections.abc import Callable

from app.host.compat import Obj
from app.host.core import N
from app.host.live import Live, Watcher
from tests.test_host_core import input_, plain, rx

STORY = [
    "어서 와요! 오늘은 패딩을 같이 볼 거예요.",
    "저는 AI 진행자 솔이예요. 천천히 볼게요.",
    "덕다운 롱패딩부터 볼게요.",
]


class Mouth:
    """소리를 손으로 만들어 주는 목소리. have에 넣은 글만 소리가 있다."""

    def __init__(self) -> None:
        self.have: set[str] = set()
        self.spoken: list[str] = []
        self.wanted: list[str] = []
        self.rushed: list[str] = []
        self.stopped = 0
        self.begin: Callable[[float], None] = lambda sec: None
        self.finish: Callable[[], None] = lambda: None
        self.judge: Callable[[list[str]], bool] = lambda texts: self.have.issuperset(texts)
        self.long: float | None = None  # 적으면 말하자마자 이 길이의 소리가 난다

    def ready(self, texts: list[str]) -> None:
        self.wanted = texts

    def rush(self, texts: list[str]) -> None:
        self.rushed = texts

    def made(self, texts: list[str]) -> bool:
        return self.judge(texts)

    def play(self, text, started, ended, failed, energy) -> None:
        self.spoken.append(text)
        self.begin, self.finish = started, ended
        if self.long:
            started(self.long)

    def stop(self) -> None:
        self.stopped += 1


class Log(Watcher):
    def __init__(self) -> None:
        self.aired = 0
        self.errors: list[str] = []
        self.cuts: list[Obj] = []

    def air(self) -> None:
        self.aired += 1

    def cut(self, line: Obj) -> None:
        self.cuts.append(line)

    def error(self, code: str, running: bool) -> None:
        self.errors.append(code)


class LiveTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self) -> None:
        self.now = 0.0
        self.asked: list[str] = []
        self.answers = 99  # 이만큼만 답하고 그 뒤로는 답하지 않는다
        self.mouth, self.log = Mouth(), Log()

    def live(self, seed: int = 7) -> Live:
        async def ask(role: str, prompt: str) -> str:
            self.asked.append(prompt)
            if len(self.asked) > self.answers:
                await asyncio.Event().wait()
            return json.dumps({"say": STORY})

        return Live(input_("padding"), 10, ask, self.log, seed=seed, clock=lambda: self.now)

    async def step(self, live: Live, ms: float = 5) -> None:
        """AI의 답이 들어올 틈을 주고 시계를 조금 민다."""
        for _ in range(3):
            await asyncio.sleep(0)
        self.now += ms
        live.tick()

    async def test_급한_일은_말하다가_끊고_알린_뒤_끊긴_문장을_다시_한다(self) -> None:
        live, mouth = self.live(), self.mouth
        mouth.long = 4
        mouth.judge = lambda texts: True
        live.play(mouth)
        await self.step(live)
        self.assertEqual(len(mouth.spoken), 1)
        s = live.show.s
        product = s.shown.name if s.shown else s.product
        sizes = [key.split("|") for key in s.stock.__dict__]
        size = next(size for name, size in sizes if name == product)
        other = next(pair for pair in sizes if pair[0] != product)
        # 다른 상품의 품절은 끊지 않는다.
        live.push(Obj(type="stock", product=other[0], size=other[1], left=0))
        live.tick()
        self.assertEqual(len(mouth.spoken), 1)
        # 답하느라 접은 이야기가 있어도 끊을 수 있다.
        s.broke = Obj(t=0, product=product, said=[], rest=[])
        mouth.judge = lambda texts: len(texts) > 2
        live.push(Obj(type="stock", product=product, size=size, left=0))
        live.tick()
        self.assertEqual(mouth.stopped, 0, "알릴 말의 소리가 되기 전에는 끊지 않는다")
        self.assertEqual(len(mouth.rushed), 2, "놀라는 말과 알릴 말을 먼저 만들게 한다")
        mouth.judge = lambda texts: True
        live.tick()
        self.assertEqual((mouth.stopped, len(self.log.cuts)), (1, 1))
        # 끊자마자 말하지 않고 한 박자 멈춘다.
        self.assertEqual(len(mouth.spoken), 1)
        self.assertTrue(0.4 < live.mute - live.t < 0.9)
        live.mute = 0
        live.tick()
        self.assertRegex(mouth.spoken[1], r"^(엇|앗|어), .*요!$")
        mouth.finish()
        self.assertIn(size, mouth.spoken[2])
        self.assertNotRegex(mouth.spoken[2], r"^(엇|앗|어|아|잠깐만요),")
        self.assertRegex(s.lines[0].text, r"…$")
        for _ in range(3):
            if mouth.spoken[0] in mouth.spoken[1:]:
                break
            mouth.finish()
            live.still = 0  # 문장 사이를 띄우는 시간은 건너뛴다
            live.tick()
        self.assertIn(mouth.spoken[0], mouth.spoken[1:])
        # 방금 끊었으니 또 끊지는 않는다.
        live.push(Obj(type="sale", product=product, price=1000))
        live.tick()
        self.assertEqual(mouth.stopped, 1)

    async def test_첫_이야기의_소리가_다_만들어질_때까지_켜지_않고_다음_이야기를_부탁한다(
        self,
    ) -> None:
        self.answers = 1
        live, mouth = self.live(), self.mouth
        live.play(mouth)
        await self.step(live)
        await self.step(live)
        self.assertEqual(len(self.asked), 2)
        self.assertTrue(rx(r"방금까지 한 말[^]*덕다운").test(self.asked[1]))
        self.assertEqual((self.log.aired, live.t, len(mouth.spoken)), (0, 0, 0))
        first = [q.text for q in live.show.s.queue]
        mouth.have.add(first[0])
        live.tick()
        self.assertEqual(mouth.spoken, [])
        mouth.have.update(first)
        live.tick()
        self.assertEqual((self.log.aired, mouth.spoken), (1, first[:1]))
        # 멈추라고 하면 하던 문장까지만 말하고 멈췄다가, 다시 켜면 다음 문장부터 잇는다.
        live.leave()
        live.tick()
        self.assertTrue(live.running)
        live.done()
        live.tick()
        self.assertEqual((live.running, len(mouth.spoken)), (False, 1))
        live.play(mouth)
        live.still = 0
        live.tick()
        self.assertEqual((live.running, mouth.spoken), (True, first[:2]))

    async def test_목소리가_늦으면_소리_없이_시작하지_않고_끝내_안_되면_알리고_자막으로_켠다(
        self,
    ) -> None:
        live, mouth = self.live(), self.mouth
        self.now = 1_000_000
        live.play(mouth)
        await self.step(live)
        live.wrote = self.now - 40_000
        live.readied = 0
        live.tick()
        self.assertEqual((self.log.aired, live.t, len(mouth.spoken)), (0, 0, 0))
        # 켜지는 동안 못 만든 소리를 다시 시킨다.
        self.assertIn(live.show.s.queue[0].text, mouth.wanted)
        live.wrote = self.now - N.prep * 1000 - 1
        live.tick()
        self.assertEqual((self.log.aired, self.log.errors, live.voice), (1, ["voice"], None))
        self.assertEqual(len(live.show.s.lines), 1)

    async def test_방송_중에_소리를_켜면_첫_소리가_될_때까지_자막으로_잇는다(self) -> None:
        live, mouth = self.live(), self.mouth
        live.play(None)
        await self.step(live)
        live.set_voice(mouth)

        def go_on() -> None:
            live.done()
            live.still = 0
            live.tick()

        go_on()
        self.assertEqual(mouth.spoken, [])
        self.assertTrue(live.line.shown and live.line.until > live.t)
        mouth.have.add(live.show.s.queue[0].text)
        go_on()
        self.assertEqual(mouth.spoken, [live.line.text])

    async def test_다음_말의_소리가_아직이면_만드는_만큼_쉬는_시간에서_미리_뺀다(self) -> None:
        live, mouth = self.live(), self.mouth
        live.play(mouth)
        await self.step(live)
        mouth.have.update(q.text for q in live.show.s.queue)
        live.tick()
        mouth.begin(3)
        second = live.show.s.queue[0].text
        live.lag = 1.2
        mouth.finish()
        live.still = live.t + 2
        live.tick()
        self.assertEqual(len(mouth.spoken), 1, "소리가 되어 있으면 다 쉬고 말한다")
        mouth.have.discard(second)
        live.tick()
        self.assertEqual(len(mouth.spoken), 1)
        live.still = live.t + 1.1
        live.tick()
        self.assertEqual(mouth.spoken[1:], [second])

    async def test_시작_수가_같으면_두_방송은_같은_조건으로_시작한다(self) -> None:
        def start(seed: int) -> dict:
            return plain(self.live(seed).show.s)

        self.assertEqual(start(7), start(7))
        self.assertNotEqual(start(7), start(8))

    async def test_나란히_도는_방송은_서로의_빠르기를_바꾸지_않는다(self) -> None:
        one, two = self.live(), self.live()
        one.pace = (9.0, 4.0, 5.0)
        one.tick()
        self.assertEqual((N.cps, N.took, N.ai), (9.0, 4.0, 5.0))
        two.tick()
        self.assertEqual((N.cps, N.took, N.ai), (6.4, 2.5, 2.5))

    async def test_AI가_세_번_잇달아_안_되면_멈추고_알린다(self) -> None:
        async def ask(role: str, prompt: str) -> str:
            raise ConnectionError

        live = Live(input_("padding"), 10, ask, self.log, seed=7, clock=lambda: self.now)
        live.play(None)
        for _ in range(3):
            await self.step(live, 1600)
        self.assertEqual((self.log.errors, live.running), (["unknown"] * 3, False))


if __name__ == "__main__":
    unittest.main()
