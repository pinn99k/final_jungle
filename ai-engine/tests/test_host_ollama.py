"""솔이의 AI를 부르는 부분의 시험. 진짜 서버는 부르지 않는다."""

import asyncio
import json
import os
import unittest
from unittest.mock import patch

import httpx2

from app.host.answer import read_bot, read_host
from app.host.compat import box
from app.host.ollama import HostFailure, Ollama, Pretend, Settings, settings

GIVEN = Settings("test-secret", "kimi-k3.1-pro", "gemma4:31b", 1.0)


class Server:
    """몇 개가 함께 불렸고 몇 개가 끊겼는지 센다."""

    def __init__(self, answer: httpx2.Response | None = None) -> None:
        self.answer = answer
        self.all = self.now = self.peak = self.cut = 0
        self.sent: list[dict] = []

    async def __call__(self, request: httpx2.Request) -> httpx2.Response:
        self.sent.append(json.loads(request.content))
        self.all += 1
        self.now += 1
        self.peak = max(self.peak, self.now)
        try:
            if self.answer is None:
                await asyncio.Event().wait()
            return self.answer
        except asyncio.CancelledError:
            self.cut += 1
            raise
        finally:
            self.now -= 1


def reply(text: str) -> httpx2.Response:
    counts = {"prompt_eval_count": 1000, "prompt_eval_cached_count": 400, "eval_count": 100}
    return httpx2.Response(200, json={"message": {"content": text}, **counts})


class CutAnswerTest(unittest.TestCase):
    """T-315-20 길어지다 잘린 답."""

    def test_keeps_finished_sentences(self) -> None:
        for raw, said in (
            ('{"block":null,"say":["첫 문장이에요.","둘째 \\"말\\"이에요.","셋째는 도', 2),
            ('{"say": ["되풀이해요.", "되풀이해요.", "되풀이해요.", "되', 1),
            ('{"say":["다 적힌 말이에요."],"pick":"s1","did":[', 1),
            ('{"block":"풀 망설임은 무엇', 0),
            ('{"say":["하나.","둘.","셋.","넷.","다섯.","여섯.","일', 5),
        ):
            with self.subTest(raw):
                answer = read_host(raw)
                self.assertTrue(answer.cut)
                self.assertEqual(len(answer.say), said)
        self.assertIsNone(read_host("답할 수 없습니다"))
        self.assertIsNone(read_host('{"say":["다 왔어요."]}').cut)


class OllamaTest(unittest.IsolatedAsyncioTestCase):
    def ollama(self, server: Server, given: Settings = GIVEN, seconds: float = 60) -> Ollama:
        client = httpx2.AsyncClient(transport=httpx2.MockTransport(server))
        self.addAsyncCleanup(client.aclose)
        return Ollama(given, client, seconds)

    async def until(self, done) -> None:
        for _ in range(200):
            if done():
                return
            await asyncio.sleep(0.005)
        self.fail("기다려도 되지 않음")

    async def test_물리면_연결이_끊기고_셋까지만_함께_부른다(self) -> None:
        server = Server()
        ollama = self.ollama(server)
        jobs = [asyncio.create_task(ollama.ask("host", "지시문", f"물음 {i}")) for i in range(5)]
        await self.until(lambda: server.now == 3)
        jobs[4].cancel()  # 자리를 기다리다 물린 것은 부르지 않는다
        jobs[0].cancel()  # 자리가 나면 넷째가 들어간다
        await self.until(lambda: server.all == 4 and server.cut == 1)
        for job in jobs:
            job.cancel()
        await asyncio.gather(*jobs, return_exceptions=True)
        self.assertEqual((server.all, server.peak, server.cut, server.now), (4, 3, 4, 0))
        # 값을 모른 채 끊긴 넷은 많아야 나갈 돈만큼 나간 것으로 센다.
        self.assertTrue(0.04 < ollama._budget._spent < 0.06)

    async def test_오래_답이_없으면_끊는다(self) -> None:
        server = Server()
        with self.assertRaises(HostFailure) as caught:
            await self.ollama(server, seconds=0.02).ask("host", "지시문", "늦은 물음")
        self.assertEqual((caught.exception.code, server.cut), ("unknown", 1))

    async def test_이번에_나갈_돈까지_더해_하루_상한을_넘으면_부르지_않는다(self) -> None:
        server = Server(reply("{}"))
        given = Settings("test-secret", "kimi-k3.1-pro", "gemma4:31b", 0.005)
        with self.assertRaises(HostFailure) as caught:
            await self.ollama(server, given).ask("host", "지시문", "물음")
        self.assertEqual((caught.exception.code, server.all), ("not_granted", 0))

    async def test_답이_오면_실제로_나간_값으로_고친다(self) -> None:
        server = Server(reply("답"))
        ollama = self.ollama(server)
        self.assertEqual(await ollama.ask("host", "지시문", "물음"), "답")
        self.assertAlmostEqual(ollama._budget._spent, (600 * 2 + 400 * 0.2 + 100 * 10) / 1e6)
        self.assertEqual(await ollama.ask("bot", "지시문", "물음"), "답")
        self.assertEqual([x["model"] for x in server.sent], ["kimi-k3.1-pro", "gemma4:31b"])

    async def test_돌려보낸_까닭에_따라_다시_부를지_정한다(self) -> None:
        for status, code in [(401, "not_granted"), (429, "rate_limited"), (500, "unknown")]:
            with self.subTest(status), self.assertRaises(HostFailure) as caught:
                await self.ollama(Server(httpx2.Response(status))).ask("host", "a", "b")
            self.assertEqual(caught.exception.code, code)
            self.assertNotIn("test-secret", str(caught.exception))

    def test_키와_모델과_상한이_다_있어야_진짜로_부른다(self) -> None:
        full = {
            "OLLAMA_API_KEY": "test-secret",
            "AI_HOST_MODEL": "gemma4:31b",
            "AI_HOST_BOT_MODEL": "",
            "AI_HOST_DAILY_USD": "2",
        }
        with patch.dict(os.environ, full):
            self.assertEqual(settings(), Settings("test-secret", "gemma4:31b", "gemma4:31b", 2.0))
        for name, wrong in [
            ("OLLAMA_API_KEY", ""),
            ("AI_HOST_MODEL", "모르는 모델"),
            ("AI_HOST_DAILY_USD", ""),
            ("AI_HOST_DAILY_USD", "많이"),
            ("AI_HOST_DAILY_USD", "nan"),
        ]:
            with self.subTest(name), patch.dict(os.environ, {**full, name: wrong}):
                self.assertIsNone(settings())


class AnswerTest(unittest.TestCase):
    def test_모양이_틀린_칸은_버린다(self) -> None:
        self.assertIsNone(read_host("음, 잘 모르겠어요"))
        self.assertEqual(read_host('{"say": [').say, [])
        got = read_host('답이에요: {"say":"한 줄","pick":3,"did":[1,null,{}],"owner":"전했다"}')
        self.assertEqual((got.say, got.pick, got.did, got.owner), (["한 줄"], "3", ["1"], None))
        bot = read_bot('{"chats":[{"id":"c1","danger":"예"},7],"topics":{"id":1},"notes":null}')
        self.assertEqual((len(bot.chats), bot.chats[0].danger), (1, False))
        self.assertEqual((bot.topics, bot.notes), ([], []))

    def test_반쪽_글자는_뗀다(self) -> None:
        self.assertEqual(read_host('{"say":["좋아요\\ud83d"]}').say, ["좋아요"])


if __name__ == "__main__":
    unittest.main()


class PretendTest(unittest.TestCase):
    def said(self, fake: Pretend, prompt: str) -> list[str]:
        return json.loads(asyncio.run(fake.ask("host", "", prompt)))["say"]

    def test_says_examples_of_the_product_on_screen(self) -> None:
        def story(product: int | None, when: str, *examples: str) -> dict:
            return {"productId": product, "when": [when], "examples": list(examples)}

        stories = [
            story(None, "방송을 켰을 때", "안녕하세요"),
            story(1, "가격을 물었을 때", "니트 가격", "니트 색"),
            story(2, "가격을 물었을 때", "코트 가격"),
            story(None, "채팅이 조용할 때", "물어보세요"),
            story(None, "방송을 끝낼 때", "고마워요"),
        ]
        fake = Pretend(box({"stories": stories}), {"니트": 1, "코트": 2}.get)
        knit, coat = "[지금] 0:00 / 40:00. 화면에 보이는 상품: 니트\n", "화면에 보이는 상품: 코트\n"
        self.assertEqual(self.said(fake, knit + "방송을 연다."), ["안녕하세요", "니트 가격"])
        self.assertEqual(self.said(fake, knit), ["니트 색"])
        self.assertEqual(self.said(fake, knit), ["물어보세요"])
        self.assertEqual(self.said(fake, coat), ["코트 가격"])
        self.assertEqual(self.said(fake, knit), ["니트 가격"])
        self.assertEqual(self.said(fake, coat + "방송을 마무리한다."), ["고마워요"])
