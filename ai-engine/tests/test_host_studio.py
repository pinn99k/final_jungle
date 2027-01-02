"""앱 서버와 방송을 주고받는 부분의 시험. AI와 목소리는 가짜이고, 시계만 진짜다."""

import asyncio
import json
import re
import threading
import time
import unittest
from unittest.mock import patch

import numpy as np
from fastapi.testclient import TestClient

from app.host import studio as host
from app.host import voice
from app.host.compat import Obj
from app.host.core import Show
from app.host.foresee import foresee
from app.host.live import Watcher
from app.host.ollama import HostFailure, Pretend
from app.host.readable import halves, readable
from app.main import app
from tests.test_host_core import input_, plain

RATE = 1000


class Quick:
    """말마다 0.3초짜리 소리를 바로 만든다. broken에 넣은 말은 못 만든다."""

    name = "quick"

    def __init__(self) -> None:
        self.made: list[str] = []
        self.broken = False

    def make(self, text: str, hurry: bool) -> tuple[np.ndarray, int]:
        if self.broken:
            raise RuntimeError("소리가 안 됨")
        self.made.append(text)
        return np.ones(int(RATE * 0.3)), RATE


def prepared() -> dict:
    """백엔드가 준비시킬 때 보내는 모양."""
    given = plain(input_("padding"))
    return {
        "title": given["product"]["title"],
        "company": given["product"]["company"],
        "now": given["product"]["now"],
        "minutes": 40,
        "products": given["product"]["products"],
        "answers": [{"productId": None, "answer": None, **a} for a in given["product"]["answers"]],
        "order": given["stories"]["analysis"]["order"],
        "worries": given["stories"]["analysis"]["worries"],
        "stories": [{"productId": None, "event": None, **s} for s in given["stories"]["stories"]],
    }


def crowded(many: int) -> dict:
    """상품이 many개인 방송. 상품마다 가격 이야기가 하나씩 있다."""
    given = prepared()
    product, story = given["products"][0], given["stories"][0]
    ids = range(1, many + 1)
    return given | {
        "products": [product | {"id": id, "name": f"겨울옷 {id}호"} for id in ids],
        "answers": [],
        "order": list(ids),
        "stories": [story | {"id": f"s{id}", "productId": id} for id in ids],
    }


class Server:
    """code를 적으면 그 까닭으로 답하지 않고, 비우면 답한다."""

    def __init__(self, code: str | None) -> None:
        self.code, self.calls = code, 0

    async def ask(self, role: str, fixed: str, prompt: str) -> str:
        self.calls += 1
        if self.code:
            raise HostFailure("시험", self.code)
        return json.dumps({"say": [f"{self.calls}번째로 걸어 보는 겨울 길이에요."]})


class Helper:
    """손님의 글을 모두 질문으로 정리하고, 두 문장으로 답한다."""

    async def ask(self, role: str, fixed: str, prompt: str) -> str:
        if role == "host":
            return json.dumps(
                {"say": ["첫째, 택배 회사는 제가 몰라요.", "둘째, 택배 도착은 주문 화면에 나와요."]}
            )
        sorted_ = json.loads(
            await Pretend(Obj(stories=[]), lambda name: None).ask(role, fixed, prompt)
        )
        for topic in sorted_["topics"]:
            topic.update(kind="질문", label="택배 회사")
        return json.dumps(sorted_)


class StudioTest(unittest.TestCase):
    def setUp(self) -> None:
        self.maker = Quick()
        for change in (
            patch.object(voice, "load", lambda: self.maker),
            patch.object(voice, "pack", lambda wave, rate: b"mp3"),
            patch.object(host, "settings", lambda: None),
        ):
            change.start()
            self.addCleanup(change.stop)
        self.client = TestClient(app)
        self.client.__enter__()
        self.addCleanup(self.client.__exit__, None, None, None)
        self.wait_open()
        self.seen = 0
        self.turn = 0
        self.news: list[dict] = []

    def wait_open(self) -> None:
        while self.client.get("/host/sounds/none").status_code == 503:
            time.sleep(0.01)

    @property
    def studio(self) -> host.Studio:
        return app.state.studio.result()

    def beat(self, open: bool = False, *events: dict) -> dict:
        self.turn += 1
        given = {"seen": self.seen, "turn": self.turn, "open": open, "events": list(events)}
        response = self.client.post("/host/7/beat", json=given)
        self.assertEqual(response.status_code, 200, response.text)
        body = response.json()
        self.news += body["news"]
        self.seen = max([self.seen, *(n["seq"] for n in body["news"])])
        return body

    def until(self, what, *events: dict, open: bool = False, seconds: float = 8) -> dict:
        """what이 참이 될 때까지 묻는다."""
        limit = time.monotonic() + seconds
        body = self.beat(open, *events)
        while not what(body):
            self.assertLess(time.monotonic(), limit, [x["text"] for x in self.lines()])
            time.sleep(0.05)
            body = self.beat()
        return body

    def lines(self) -> list[dict]:
        return [n for n in self.news if n["type"] == "line"]

    def put(self) -> None:
        response = self.client.put("/host/7", json=prepared())
        self.assertEqual(response.status_code, 202, response.text)

    def start(self) -> None:
        self.put()
        self.until(lambda b: b["state"] == "ready")
        self.until(lambda b: self.lines(), open=True)

    def test_opens_only_when_told_and_ready(self) -> None:
        """T-315-14 준비된 뒤에 켜라고 해야 말을 시작한다."""
        self.put()
        self.beat(open=True)  # 준비가 덜 됐을 때의 켜기는 듣지 않는다
        self.until(lambda b: b["state"] == "ready")
        time.sleep(0.4)
        self.assertEqual(self.beat()["state"], "ready")
        self.assertEqual(self.news, [])
        self.assertEqual(self.until(lambda b: self.lines(), open=True)["state"], "live")
        first = self.lines()[0]
        self.assertEqual(first["durationMs"], 300)
        self.assertEqual([s["ms"] for s in first["sounds"]], [300])
        self.assertEqual(first["faces"][0]["atMs"], 0)
        self.assertLess(first["agoMs"], 1000)

    def test_gives_every_line_once_with_its_sound(self) -> None:
        """T-315-14 말마다 한 번씩, 소리와 함께 온다."""
        self.start()
        self.until(lambda b: len(self.lines()) >= 3, seconds=15)
        ids = [line["id"] for line in self.lines()]
        self.assertEqual(len(ids), len(set(ids)))
        for line in self.lines():
            self.assertNotIn("{", line["text"])
            for sound in line["sounds"]:
                got = self.client.get(f"/host/sounds/{sound['key']}")
                self.assertEqual((got.status_code, got.content), (200, b"mp3"))
        self.assertEqual(self.client.get("/host/sounds/none").status_code, 404)

    def test_sold_out_is_said_with_a_sound_made_before(self) -> None:
        """T-315-14 품절은 미리 만들어 둔 소리로 말한다."""
        self.start()
        shown = prepared()["products"][0]
        stage = self.studio.stages[7]
        self.until(lambda b: stage.standing and stage.throat.made(stage.standing))
        made = len(self.maker.made)
        out = re.compile("숏패딩 S.*(다 나갔|다 팔렸|품절|마지막 하나까지|남은 게 없)")
        gone = [{**o, "stock": 0 if o["size"] == "S" else 9} for o in shown["options"]]
        self.until(
            lambda b: any(out.search(x["text"]) for x in self.lines()),
            {"type": "stock", "productId": shown["id"], "options": gone},
            seconds=15,
        )
        said = next(x for x in self.lines() if out.search(x["text"]))
        self.assertIn(said["text"], self.maker.made[:made])
        self.assertEqual(len(said["sounds"]), 1)

    def test_chat_is_answered_with_its_number(self) -> None:
        self.start()
        ask = {"type": "chat", "id": 41, "name": "지민", "text": "하이넥 숏패딩 얼마예요?"}
        self.until(lambda b: any(41 in x["chatIds"] for x in self.lines()), ask, seconds=15)
        line = next(x for x in self.lines() if 41 in x["chatIds"])
        self.assertEqual(line["replyTo"], {"nickname": "지민", "text": ask["text"]})
        self.assertIn("89,900", line["text"])

    def test_answers_trial_chats_too(self) -> None:
        """T-315-27 시험으로 보낸 글은 번호가 음수여도 답하고, 진짜 글과 섞이지 않는다."""
        self.start()
        text = "하이넥 숏패딩 얼마예요?"
        self.beat(True, {"type": "chat", "id": 41, "name": "지민", "text": "안녕하세요"})
        ask = {"type": "chat", "id": -900, "name": "모카", "text": text}
        self.until(lambda b: any(-900 in x["chatIds"] for x in self.lines()), ask, seconds=15)
        line = next(x for x in self.lines() if -900 in x["chatIds"])
        self.assertEqual(line["replyTo"], {"nickname": "모카", "text": text})
        before = len(self.studio.stages[7].chats)
        for id in (-900, 41):
            self.beat(True, {"type": "chat", "id": id, "name": "모카", "text": "또 온 글"})
        self.assertEqual(len(self.studio.stages[7].chats), before)

    def test_counts_a_batch_sent_again_only_once(self) -> None:
        """T-315-40 들었는데 답이 가다가 끊겨 같은 묶음이 다시 와도 주문과 입장을 한 번만 센다."""
        self.start()
        shown = prepared()["products"][0]["id"]
        state = self.studio.stages[7].live.show.s
        joined = state.joined
        events = [{"type": "order", "productId": shown}, {"type": "join", "count": 4}]
        self.beat(True, *events)
        for _ in range(3):
            self.turn -= 1
            self.beat(True, *events)
        self.assertEqual((len(state.orders), state.joined - joined), (1, 4))
        self.beat(True, *events)
        self.assertEqual((len(state.orders), state.joined - joined), (2, 8), "새 묶음은 센다")

    def test_prepares_as_many_products_as_a_script_has(self) -> None:
        """T-315-41 대본을 쓸 수 있는 상품 수(50개)까지 준비하고, 넘으면 받지 않는다."""
        for many, status in ((31, 202), (50, 202), (51, 422)):
            with self.subTest(many):
                given = crowded(many)
                self.assertEqual(self.client.put("/host/7", json=given).status_code, status)
                if status == 202:
                    self.turn = 0
                    self.until(lambda b: b["state"] == "ready", seconds=20)

    def test_keeps_products_of_the_same_name_apart(self) -> None:
        """T-315-42 이름이 같은 상품도 재고와 번호가 섞이지 않는다."""
        given = crowded(3)
        for product, name, stock in zip(
            given["products"], ("패딩", "패딩", "패딩 2"), (3, 0, 5), strict=True
        ):
            product.update(name=name, options=[{"color": None, "size": "M", "stock": stock}])
        self.assertEqual(self.client.put("/host/7", json=given).status_code, 202)
        stage = self.studio.stages[7]
        names = [stage.names[p["id"]] for p in given["products"]]
        self.assertEqual(names, ["패딩", "패딩 3", "패딩 2"])
        self.assertEqual([stage.ids[name] for name in names], [p["id"] for p in given["products"]])
        left = [stage.live.show.s.stock[f"{name}|M"] for name in names]
        self.assertEqual(left, [3, 0, 5])

    def test_does_not_open_without_sound(self) -> None:
        self.studio.sounds = None
        self.put()
        body = self.beat(open=True)
        self.assertEqual((body["state"], body["trouble"]), ("broken", "voice"))

    def test_answers_while_the_voice_opens(self) -> None:
        """T-315-16 목소리를 여는 동안에도 다른 요청에 답하고, 방송 준비는 바로 돌려보낸다."""
        go = threading.Event()
        with patch.object(voice, "load", lambda: go.wait(5) and self.maker), TestClient(app) as new:
            began = time.monotonic()
            self.assertEqual(new.get("/stt-health").status_code, 200)
            self.assertEqual(new.put("/host/7", json=prepared()).status_code, 503)
            self.assertLess(time.monotonic() - began, 1)
            go.set()
            while new.put("/host/7", json=prepared()).status_code == 503:
                time.sleep(0.01)
            self.assertLess(time.monotonic() - began, 3)
            self.assertEqual(new.post("/host/7/beat", json={"seen": 0, "turn": 1}).status_code, 200)

    def test_every_sentence_of_an_answer_says_whose_it_is(self) -> None:
        """T-315-4 답이 여러 문장이면 모두 어느 글의 답인지 적고, 끼어든 말과 섞이지 않는다."""
        self.start()
        self.studio.ollama = Helper()
        ask = {"type": "chat", "id": 41, "name": "지민", "text": "택배는 어디 거로 와요?"}
        self.until(lambda b: any("둘째" in x["text"] for x in self.lines()), ask, seconds=20)
        told = [x for x in self.lines() if "째, " in x["text"]]
        self.assertGreaterEqual(len(told), 2, [x["text"] for x in self.lines()])
        for line in told:
            self.assertEqual(line["chatIds"], [41], line["text"])
            self.assertEqual(line["replyTo"]["nickname"], "지민")

    def test_forgets_broadcasts_nobody_asks_about(self) -> None:
        """T-315-14 묻지 않는 방송은 버린다."""
        self.start()
        self.studio.stages[7].touched -= host.DESERTED_SECONDS + 1
        self.client.portal.call(self.studio.sweep)
        response = self.client.post("/host/7/beat", json={"seen": 0, "turn": 1})
        self.assertEqual(response.status_code, 404)

    def test_stops(self) -> None:
        self.start()
        self.assertEqual(self.client.delete("/host/7").status_code, 204)
        self.assertEqual(self.client.delete("/host/7").status_code, 204)
        self.assertEqual(
            self.client.post("/host/7/beat", json={"seen": 0, "turn": 1}).status_code, 404
        )

    def test_tries_again_after_ai_or_voice_stops(self) -> None:
        self.start()
        stage = self.studio.stages[7]
        with patch.object(host, "AGAIN_SECONDS", 0.2):
            self.client.portal.call(stage.live.pause)
            self.client.portal.call(stage.error, "unknown", False)
            self.assertEqual(self.beat()["state"], "live")
            before = len(self.lines())
            self.until(lambda b: len(self.lines()) > before + 1, seconds=15)

    def test_keeps_asking_ai_while_it_answers(self) -> None:
        """T-315-14 AI가 답하는 동안은 예시로 갈아타지 않는다."""
        self.start()
        self.studio.ollama = Server(None)
        self.until(lambda b: len(self.lines()) > 6, seconds=20)
        self.assertGreater(self.studio.ollama.calls, 1)
        self.assertEqual(self.studio.stages[7].resting, 0)

    def test_listens_only_to_what_it_means_to(self) -> None:
        """엔진이 부르는 이름과 우연히 겹친 함수가 있으면 엉뚱한 때 불린다."""
        heard = {name for name in vars(host.Stage) if name in vars(Watcher) and name[0] != "_"}
        self.assertEqual(heard, {"line", "cut", "change", "error", "end"})

    def test_goes_on_with_approved_examples_when_ai_is_not_allowed(self) -> None:
        """T-315-14 AI가 허락되지 않으면 승인한 예시로 이어 간다."""
        for code, most in (("not_granted", 1), ("unknown", 3)):
            with self.subTest(code), patch.object(host, "AGAIN_SECONDS", 60):
                self.news.clear()
                self.seen = self.turn = 0
                self.start()
                before = len(self.lines())
                self.studio.ollama = refused = Server(code)
                self.until(lambda b, before=before: len(self.lines()) > before + 6, seconds=30)
                self.assertIn(refused.calls, range(1, most + 1))
                self.assertEqual(self.beat()["state"], "live")
                self.assertGreater(len({line["text"] for line in self.lines()[-6:]}), 2)
                self.studio.ollama = None

    def test_trial_stops_instead_of_using_examples(self) -> None:
        """T-315-35 시험 방송은 AI를 못 부르면 예시로 갈아타지 않고 멈춘다."""
        strict = prepared() | {"strict": True}
        self.assertEqual(self.client.put("/host/7", json=strict).status_code, 202)
        self.until(lambda b: b["state"] == "broken")
        self.assertEqual(self.lines(), [], "AI 설정이 없으면 한마디도 하지 않는다")
        for code in ("not_granted", "unknown"):
            with self.subTest(code):
                self.news.clear()
                self.seen = 0
                self.studio.ollama = Server(None)
                self.client.put("/host/7", json=strict)
                self.until(lambda b: b["state"] == "ready")
                self.beat(open=True)
                self.until(lambda b: self.lines())
                self.studio.ollama = Server(code)
                self.until(lambda b, code=code: b["trouble"] == code, seconds=30)
                called = self.studio.ollama.calls
                time.sleep(0.5)
                self.assertEqual(self.studio.ollama.calls, called, "멈춘 뒤에는 부르지 않는다")
                self.assertEqual(self.studio.stages[7].resting, 0, "예시로 쉬어 가지 않는다")


class ForeseeTest(unittest.TestCase):
    def test_says_exactly_what_the_show_would_say(self) -> None:
        for name in ("padding", "kitchen"):
            with self.subTest(name):
                show = Show(input_(name), Obj(minutes=40, live=True, seed=3))
                before = json.dumps(plain(show.s), ensure_ascii=False, default=str)
                texts = foresee(show, 5.0)
                self.assertEqual(json.dumps(plain(show.s), ensure_ascii=False, default=str), before)
                product = show.materials.product.products[0]
                size = product.options[0].size if len(product.options) > 1 else None
                show.push(Obj(type="stock", product=product.name, size=size, left=0, t=5.0))
                for text in show.pending(5.0).texts:
                    self.assertIn(text, texts)

    def test_makes_what_is_on_screen_first(self) -> None:
        """T-315-22 목소리가 느려도 지금 보여 주는 상품이 다 팔린 말부터 만들어 둔다."""
        show = Show(input_("kitchen"), Obj(minutes=40, live=True, seed=3))
        product = show.materials.product.products[0]
        show.s.shown = Obj(name=product.name, t=0)
        texts = foresee(show, 5.0)
        show.push(Obj(type="stock", product=product.name, size=None, left=0, t=5.0))
        self.assertEqual(texts[:2], show.pending(5.0).texts)


class SoundsTest(unittest.IsolatedAsyncioTestCase):
    async def test_makes_the_same_text_once_and_drops_old_ones(self) -> None:
        maker = Quick()
        with patch.object(voice, "pack", lambda wave, rate: b"x" * 10):
            sounds = voice.Sounds(maker, keep_bytes=20)
            await asyncio.gather(sounds.make("하나"), sounds.make("하나"))
            self.assertEqual(maker.made, ["하나"])
            await sounds.make("둘")
            sounds.find("하나")
            await sounds.make("셋")
        self.assertIsNotNone(sounds.find("하나"))
        self.assertIsNone(sounds.find("둘"))

    async def test_urgent_words_go_before_what_is_being_prepared(self) -> None:
        """T-315-22 급한 말은 줄 서 있는 말을 앞질러 만든다."""
        go = threading.Event()
        maker = Quick()
        quick = maker.make
        maker.make = lambda text, hurry: (hurry or go.wait(5)) and quick(text, hurry)
        with patch.object(voice, "pack", lambda wave, rate: b"mp3"):
            throat = voice.Throat(voice.Sounds(maker))
            throat.ready(["다음 이야기예요."])
            await asyncio.sleep(0.05)
            throat.rush(["다 나갔어요."])
            throat.rush(["다 나갔어요."])
            while not throat.made(["다 나갔어요."]):
                await asyncio.sleep(0.01)
            self.assertEqual(maker.made, ["다 나갔어요."])
            go.set()
            while not throat.made(["다음 이야기예요."]):
                await asyncio.sleep(0.01)
        throat.close()

    async def test_does_not_read_the_fake_mark_aloud(self) -> None:
        """T-322-17 가짜 대본이라는 표시는 화면에만 보이고 소리로 읽지 않는다."""
        maker = Quick()
        with patch.object(voice, "pack", lambda wave, rate: b"mp3"):
            await voice.Sounds(maker).make("(가짜 대본) 저는 AI예요.")
        self.assertEqual(maker.made, ["저는 AI예요."])

    async def test_long_text_starts_before_its_second_half_is_made(self) -> None:
        text = "이 패딩은 겉감이 아주 부드러운 편이에요, 그래서 안에 니트를 입어도 움직이기 편하고 따뜻해요."
        said: list[float] = []
        over = asyncio.Event()
        with patch.object(voice, "pack", lambda wave, rate: b"mp3"):
            throat = voice.Throat(voice.Sounds(Quick()))
            throat.play(text, said.append, over.set, self.fail, 1)
            while not said:
                await asyncio.sleep(0.01)
            self.assertEqual(len(throat.parts), len(halves(text)))
            await asyncio.wait_for(over.wait(), 3)
        self.assertEqual(throat.parts, [])

    def test_trim_cuts_silence_around_the_voice(self) -> None:
        wave = np.concatenate([np.zeros(500), np.ones(1000), np.zeros(2000)])
        self.assertEqual(len(voice.trim(wave, 1000, ".")), 40 + 999 + 250)
        self.assertEqual(len(voice.trim(wave, 1000, "요")), 40 + 999 + 120)


class ReadableTest(unittest.TestCase):
    def test_numbers_and_units_become_words(self) -> None:
        for text, spoken in (
            ("89,900원이에요.", "팔만 구천구백원이에요."),
            ("2벌 남았어요", "두 벌 남았어요"),
        ):
            self.assertEqual(readable(text), spoken)


if __name__ == "__main__":
    unittest.main()
