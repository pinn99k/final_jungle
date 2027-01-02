"""AI 방송을 진행한다. 앱 서버가 준비를 시키고, 0.5초마다 생긴 일을 알리며 그사이 나온 말을 가져간다 (#315).

방송은 이 서버의 메모리에만 있다. 서버가 꺼졌다 켜지면 앱 서버가 남은 시간으로 다시 준비시킨다.
"""

import asyncio
import logging
import math
import secrets
import time
import traceback
from collections import Counter
from collections.abc import AsyncIterator, Iterable
from contextlib import asynccontextmanager
from itertools import count
from typing import Annotated, Literal

import httpx2
from fastapi import APIRouter, Depends, FastAPI, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.host import voice
from app.host.compat import Obj, box
from app.host.events import FLINCH, OOPS
from app.host.foresee import foresee
from app.host.live import Live, Watcher
from app.host.ollama import HostFailure, Ollama, Pretend, purse, settings

log = logging.getLogger("uvicorn.error")

# 임시. 앱 서버가 이만큼 묻지 않으면 아무도 듣지 않는 방송이다. AI에게 돈을 쓰지 않게 끝낸다.
DESERTED_SECONDS = 60.0
# 임시. AI나 목소리가 잇달아 안 되면 이만큼 지난 뒤에 다시 불러 본다.
AGAIN_SECONDS = 10.0
# 임시. 잇달아 이만큼(약 1초) 판단하지 못하면 고장으로 본다.
MOST_SLIPS = 20
# 급한 말을 다시 뽑아 보는 간격
FORESEE_SECONDS = 2.0
# 앱 서버가 0.5초마다 가져가므로 몇 분치면 넉넉하다.
KEEP_NEWS = 400

Name = Annotated[str, Field(max_length=200)]


class Option(BaseModel):
    color: str | None
    size: str | None
    stock: int = Field(ge=0)


class Fact(BaseModel):
    label: str
    value: str


class Product(BaseModel):
    id: int
    name: Name
    kind: str | None
    price: int = Field(ge=0)
    description: str | None
    options: list[Option]
    features: list[Fact]
    notices: list[Fact]


class Answered(BaseModel):
    productId: int | None
    question: str
    answer: str | None


class Story(BaseModel):
    id: str
    productId: int | None
    topic: str
    must: list[str]
    facts: list[str]
    when: list[str]
    examples: list[str]
    event: str | None


class Prepare(BaseModel):
    """방송 하나를 진행하는 데 드는 것. 기업이 승인한 대본과, 방송할 때의 값과 재고다."""

    title: str
    company: str
    now: str
    minutes: float = Field(gt=0, le=60)
    products: list[Product] = Field(min_length=1, max_length=50)
    answers: list[Answered]
    order: list[int]
    worries: list[str]
    stories: list[Story] = Field(min_length=1)


class Chat(BaseModel):
    type: Literal["chat"]
    id: int
    name: Name
    text: str = Field(max_length=1000)


class Join(BaseModel):
    type: Literal["join"]
    count: int = Field(ge=1)


class Order(BaseModel):
    type: Literal["order"]
    productId: int
    name: Name | None = None


class Stock(BaseModel):
    """그 상품의 모든 칸을 보낸다. 무엇이 달라졌는지는 여기서 견준다."""

    type: Literal["stock"]
    productId: int
    options: list[Option]


class Price(BaseModel):
    """파는 값이 바뀌었다. 준비할 때의 값보다 싸면 할인이다."""

    type: Literal["price"]
    productId: int
    price: int = Field(ge=0)


Event = Annotated[Chat | Join | Order | Stock | Price, Field(discriminator="type")]


class Reaction(BaseModel, extra="forbid"):
    productId: int
    type: Literal[
        "PRODUCT_CLICKED",
        "SCENE_VIEWED",
        "MODEL_FRONT",
        "MODEL_RIGHT",
        "MODEL_BACK",
        "MODEL_LEFT",
        "MODEL_ZOOM",
    ]
    visitorCount: int = Field(ge=5)


class Beat(BaseModel):
    """seen은 마지막으로 받은 소식의 번호. open이면 방송을 켠다. turn은 events 한 묶음의 번호다."""

    seen: int = Field(ge=0)
    turn: int = Field(ge=1)
    open: bool = False
    events: list[Event] = Field(default=[], max_length=500)
    reactions: list[Reaction] | None = None


# 엔진의 얼굴 → 화면이 그리는 표정(#315)
FACE = {"편안": "relaxed", "웃음": "happy", "신남": "happy", "진지": "neutral", "미안": "sad"}
STARTLED = {*OOPS, *(text for texts in FLINCH.__dict__.values() for text in texts)}
GESTURE = {"인사": "greet", "끝인사": "bow", "상품": "show", "답": "nod", "사담": "idle"}


def label(option: Option) -> str:
    """엔진은 사이즈로만 나눠 센다. 사이즈가 없으면 색으로 나눈다."""
    return option.size or option.color or ""


def counted(options: list[Option]) -> dict[str, int]:
    """색이 여럿이면 같은 사이즈끼리 더한다."""
    left: Counter[str] = Counter()
    for option in options:
        left[label(option)] += option.stock
    return dict(left)


def distinct(names: Iterable[str]) -> list[str]:
    """엔진은 이름으로 상품을 가린다. 같은 이름이 또 나오면 어느 상품도 쓰지 않는 번호를 붙인다."""
    names = list(names)
    taken, out = set(names), []
    for index, name in enumerate(names):
        if name in names[:index]:
            number = next(n for n in count(2) if f"{name} {n}" not in taken)
            name = f"{name} {number}"
            taken.add(name)
        out.append(name)
    return out


def materials(given: Prepare) -> Obj:
    """앱 서버가 보낸 것을 엔진이 읽는 모양으로 바꾼다."""
    products = []
    for product, name in zip(given.products, distinct(p.name for p in given.products), strict=True):
        products.append(
            {
                **product.model_dump(),
                "name": name,
                "description": product.description or "",
                "options": [
                    {"color": None, "size": size or None, "stock": left}
                    for size, left in counted(product.options).items()
                ],
                "blanks": [],
            }
        )
    return box(
        {
            "product": {
                "title": given.title,
                "company": given.company,
                "now": given.now,
                "products": products,
                "answers": [each.model_dump() for each in given.answers],
            },
            "stories": {
                "analysis": {"order": given.order, "worries": given.worries},
                "stories": [story.model_dump() for story in given.stories],
            },
            "talk": {"items": []},
            "regulars": {"users": {}},
        }
    )


def rehearsal(given: Prepare) -> Obj:
    """AI 없이 돌려 말할 대본. AI는 가격을 상품에서 읽지만, 여기서는 예시를 그대로 말하므로 채워 둔다."""
    prices = {p.id: f"{p.price:,}원" for p in given.products}
    stories = [s.model_dump() for s in given.stories if not s.event]
    for story in stories:
        price = prices.get(story["productId"], "")
        story["examples"] = [text.replace("{가격}", price) for text in story["examples"]]
    return box({"stories": stories})


class Stage(Watcher):
    """진행 중인 방송 하나와, 앱 서버가 가져갈 소식."""

    def __init__(self, given: Prepare, ask, sounds: voice.Sounds | None, seed: int | None = None):
        self.given = given
        self.materials = materials(given)
        self.names = {p.id: p.name for p in self.materials.product.products}
        self.ids = {name: id for id, name in self.names.items()}
        self.prices = {p.id: p.price for p in given.products}
        self.stock = {p.id: counted(p.options) for p in given.products}
        self.chats: dict[str, tuple[int, str, str]] = {}  # 엔진의 글 번호 → 채팅 번호, 이름, 글
        self.news: list[dict] = []
        self.seq = 0
        self.broken: str | None = None
        self.ended = False
        self.opened = False
        self.posted = 0
        self.standing: list[str] = []
        self.foreseen = 0.0
        self.again: float | None = None
        self.failed = 0  # AI가 잇달아 답하지 못한 수
        self.resting = 0.0  # 이때까지 AI 대신 승인한 예시로 말한다
        self.slips = 0
        # 들은 글의 마지막 번호. 시험으로 보낸 글은 음수를 아래로 세어서(docs/api.md 7장) 따로 적는다.
        self.heard = {"진짜": 0, "시험": 0}
        self.turn = 0  # 마지막으로 들은 묶음의 번호
        self.tag = secrets.token_hex(3)
        self.touched = time.monotonic()
        self.sounds = sounds
        self.throat = voice.Throat(sounds) if sounds else None
        self.live = Live(self.materials, given.minutes, ask, self, seed=seed)
        # 엔진은 AI에게 상품을 짧은 이름으로 적어 보낸다.
        self.called = {self.live.show.short[name]: id for name, id in self.ids.items()} | self.ids
        if sounds is None:
            self.broken = "voice"
        self.task = asyncio.get_running_loop().create_task(self.run())

    async def run(self) -> None:
        live = self.live
        if self.throat is None:
            return  # 켤 수 없는 방송이라 AI도 부르지 않는다
        live.play(self.throat)
        live.leave()  # 준비는 마치되, 앱 서버가 켜라고 할 때까지 시작하지 않는다
        while not live.over and not self.broken:
            self.recover()
            if live.running:
                self.step()
            await asyncio.sleep(0.05)
        while live.jobs:
            await asyncio.wait(live.jobs)

    def step(self) -> None:
        try:
            self.live.tick()
            self.prepare_standing()
            self.slips = 0
        except Exception as error:
            # 한 번 틀렸다고 방송을 멈추지 않고 다음 차례에 다시 본다. 오류의 글에는 손님의 말이 있을 수 있어 곳만 남긴다.
            self.slips += 1
            where = traceback.extract_tb(error.__traceback__)[-1]
            if self.slips == 1:
                log.error("솔이가 판단하지 못함: %s %s:%s", type(error).__name__, *where[:2])
            if self.slips >= MOST_SLIPS:
                self.broken = "engine"

    def recover(self) -> None:
        """멈췄던 AI나 목소리를 다시 불러 본다."""
        if self.again is None or time.monotonic() < self.again:
            return
        self.again = None
        if self.live.running:
            self.live.set_voice(self.throat)
        else:
            self.live.play(self.throat)

    @property
    def deserted(self) -> bool:
        return time.monotonic() - self.touched > DESERTED_SECONDS

    @property
    def state(self) -> str:
        if self.broken:
            return "broken"
        if self.ended:
            return "ended"
        if self.opened:
            return "live"
        s = self.live.show.s
        ready = s.queue and self.live.made([q.text for q in s.queue])
        return "ready" if ready else "preparing"

    def open(self) -> None:
        if not self.opened and self.state == "ready":
            self.opened = True
            self.live.leaving = False
            self.live.last = self.live.clock()

    def prepare_standing(self) -> None:
        now = time.monotonic()
        if not self.live.show.s.lines and not self.live.show.s.queue:
            return
        if now - self.foreseen < FORESEE_SECONDS:
            return
        self.foreseen = now
        texts = foresee(self.live.show, self.live.t)
        if texts != self.standing:
            self.standing = texts
            self.throat.standing(texts)

    def preload(self) -> list[str]:
        """화면이 미리 받아 둘 소리. 곧 할 말이 앞에 온다."""
        texts = [*self.throat.soon, *self.standing] if self.throat and self.sounds else []
        return list(dict.fromkeys(self.sounds.key(t) for t in texts if self.sounds.find(t)))

    def close(self) -> None:
        self.task.cancel()
        for job in self.live.jobs:
            job.cancel()
        if self.throat:
            self.throat.close()

    # ── 앱 서버가 알리는 일 ──

    def take(self, turn: int, events: list[Event], reactions: list[Reaction] | None = None) -> None:
        """앱 서버가 답을 못 받으면 같은 묶음을 같은 번호로 다시 보낸다. 주문과 입장을 두 번 세지 않게 한 번만 듣는다."""
        if turn <= self.turn:
            return
        self.turn = turn
        if reactions is not None:
            self.live.show.note_reactions(
                [
                    (r.productId, r.type)
                    for r in sorted(reactions, key=lambda r: r.visitorCount, reverse=True)
                    if r.productId in self.names
                ]
            )
        for event in events:
            self.hear(event)

    def hear(self, event: Event) -> None:
        live = self.live
        if isinstance(event, Chat):
            kind = "진짜" if event.id > 0 else "시험"
            if abs(event.id) <= self.heard[kind]:
                return  # 앱 서버가 답을 못 받아 다시 보낸 글이다
            self.heard[kind] = abs(event.id)
            before = len(live.show.s.chats)
            live.push(Obj(type="chat", name=event.name, text=event.text))
            chats = live.show.s.chats
            if len(chats) > before:
                self.chats[chats[-1].id] = (event.id, event.name, event.text)
        elif isinstance(event, Join):
            live.push(Obj(type="join", count=event.count))
        elif event.productId not in self.names:
            return
        elif isinstance(event, Order):
            live.push(Obj(type="order", product=self.names[event.productId], name=event.name))
        elif isinstance(event, Stock):
            self.count(event)
        elif event.price != self.prices[event.productId]:
            self.prices[event.productId] = event.price
            live.push(Obj(type="sale", product=self.names[event.productId], price=event.price))

    def count(self, event: Stock) -> None:
        was, now = self.stock[event.productId], counted(event.options)
        self.stock[event.productId] = now
        name = self.names[event.productId]
        for size in was | now:
            left = now.get(size, 0)
            if left != was.get(size, 0):
                alone = len(was | now) == 1
                self.live.push(
                    Obj(type="stock", product=name, size=None if alone else size, left=left)
                )

    # ── 엔진이 알리는 일 ──

    def name(self, id: object) -> str:
        """서버가 꺼졌다 켜져 다시 준비한 방송의 말이 앞에서 한 말과 같은 번호를 갖지 않게 한다."""
        return f"{self.tag}-{id}"

    def tell(self, type: str, **body: object) -> None:
        self.seq += 1
        # 몇 ms 전의 일인지는 가져갈 때 센다. 두 서버의 시계가 달라도 맞게 하려는 것이다.
        self.news.append({"seq": self.seq, "type": type, "at": time.monotonic(), **body})
        del self.news[:-KEEP_NEWS]

    def line(self, line: Obj) -> None:
        parts = self.throat.parts if self.throat and self.live.voice else []
        # 말을 끊고 놀라는 짧은 말에서만 놀란 얼굴을 한다.
        face = "surprised" if line.text in STARTLED else FACE.get(line.face, "relaxed")
        asked = next((self.chats[id] for id in line.replyTo or [] if id in self.chats), None)
        self.tell(
            "line",
            id=self.name(line.id),
            text=line.text,
            sounds=[{"key": key, "ms": round(sec * 1000)} for key, sec in parts],
            durationMs=round((line.end - line.start) * 1000),
            faces=[{"atMs": 0, "emotion": face}],
            energy=round(line.energy if line.energy is not None else 1, 2),
            gesture=GESTURE.get(line.kind, "idle"),
            productId=self.ids.get(line.product),
            replyTo={"nickname": asked[1], "text": asked[2]} if asked else None,
            chatIds=[self.chats[id][0] for id in line.replyTo or [] if id in self.chats],
        )

    def cut(self, line: Obj) -> None:
        self.tell("cut", id=self.name(line.id), afterMs=round((line.end - line.start) * 1000))

    def change(self) -> None:
        posts = self.live.show.s.botPosts
        for post in posts[self.posted :]:
            topic = next((t for t in self.live.show.s.topics if t.id == post.topic), None)
            ids = [self.chats[id][0] for id in (topic.chats if topic else []) if id in self.chats]
            self.tell(
                "reply", id=self.name(f"n{self.seq}"), to=list(post.to), text=post.text, chatIds=ids
            )
        self.posted = len(posts)

    def error(self, code: str, running: bool) -> None:
        log.warning("솔이가 막힘: %s, 도는 중=%s", code, running)
        if code == "voice" and not self.live.aired:
            self.broken = "voice"  # 소리 없이는 켜지 않는다
        elif not running and not self.opened:
            self.broken = code
        elif code == "voice" or not running:
            self.again = time.monotonic() + AGAIN_SECONDS

    def switched(self, code: str) -> bool:
        """AI를 부르지 못했다. 방송 중이면 조용해지기 전에 예시로 갈아탄다."""
        self.failed += 1
        if not self.opened or code != "not_granted" and self.failed < 3:
            return False
        log.warning("솔이가 AI 대신 예시로 말함: %s", code)
        self.failed = 0
        # 허락이 없으면 다시 불러도 같다. 방송은 끝까지 예시로 잇는다.
        self.resting = math.inf if code == "not_granted" else time.monotonic() + AGAIN_SECONDS
        return True

    def end(self) -> None:
        self.ended = True


class Studio:
    def __init__(self) -> None:
        self.stages: dict[int, Stage] = {}
        self.watching: asyncio.Task | None = None
        maker = voice.load()
        self.sounds = voice.Sounds(maker) if maker else None
        given = settings()
        self.ollama = (
            Ollama(given, httpx2.AsyncClient(), budget=purse(given.daily_usd)) if given else None
        )
        if not given:
            log.warning("AI_HOST_MODEL, OLLAMA_API_KEY, AI_HOST_DAILY_USD가 없어 가짜로 답함")

    def prepare(self, id: int, given: Prepare) -> None:
        self.drop(id)
        spare = Pretend(rehearsal(given), lambda name: stage.called.get(name))
        fixed: dict[str, str] = {}

        async def ask(role: str, prompt: str) -> str:
            if self.ollama and time.monotonic() >= stage.resting:
                try:
                    text = await self.ollama.ask(role, fixed[role], prompt)
                    stage.failed = 0
                    return text
                except HostFailure as error:
                    if not stage.switched(error.code):
                        raise
            return await spare.ask(role, fixed[role], prompt)

        stage = Stage(given, ask, self.sounds)
        if self.watching is None:
            self.watching = asyncio.create_task(self.watch())
        fixed.update(host=stage.live.fixed.host, bot=stage.live.fixed.bot)
        self.stages[id] = stage

    def sweep(self) -> None:
        """앱 서버가 더는 묻지 않는 방송을 버린다. 다시 물으면 404라 처음부터 준비하게 된다."""
        for id in [id for id, stage in self.stages.items() if stage.deserted]:
            log.warning("앱 서버가 묻지 않아 방송을 버림: %d", id)
            self.drop(id)

    async def watch(self) -> None:
        while True:
            await asyncio.sleep(DESERTED_SECONDS / 4)
            self.sweep()

    def drop(self, id: int) -> None:
        stage = self.stages.pop(id, None)
        if stage:
            stage.close()


@asynccontextmanager
async def opening(app: FastAPI) -> AsyncIterator[None]:
    """목소리를 여는 데 몇 초가 걸린다. 서버가 켜질 때 따로 열어, 그동안 다른 요청을 막지 않는다."""
    app.state.studio = asyncio.create_task(asyncio.to_thread(Studio))
    yield


router = APIRouter(lifespan=opening)


def opened(request: Request) -> Studio:
    """아직 여는 중이면 503. 기다리게 하면 앱 서버가 답을 못 받고, 준비를 두 번 시켜 돈도 두 번 나간다."""
    task: asyncio.Task[Studio] = request.app.state.studio
    if not task.done():
        raise HTTPException(503, "목소리를 여는 중")
    return task.result()


Opened = Annotated[Studio, Depends(opened)]


@router.put("/host/{id}", status_code=202)
async def prepare(id: int, given: Prepare, studio: Opened) -> dict[str, str]:
    """준비를 시작한다. 이미 있으면 버리고 처음부터 한다."""
    studio.prepare(id, given)
    return {"state": studio.stages[id].state}


@router.post("/host/{id}/beat")
async def beat(id: int, given: Beat, studio: Opened) -> dict:
    """생긴 일을 넣고, seen 뒤의 소식을 준다. 모르는 방송이면 404라 앱 서버가 다시 준비시킨다."""
    stage = studio.stages.get(id)
    if stage is None:
        raise HTTPException(404, "준비한 적이 없거나 버린 방송")
    stage.touched = time.monotonic()
    stage.take(given.turn, given.events, given.reactions if given.open else None)
    if given.open:
        stage.open()
    now = time.monotonic()
    return {
        "state": stage.state,
        "trouble": stage.broken,
        "news": [
            {**{k: v for k, v in n.items() if k != "at"}, "agoMs": round((now - n["at"]) * 1000)}
            for n in stage.news
            if n["seq"] > given.seen
        ],
        "preload": stage.preload(),
    }


@router.delete("/host/{id}", status_code=204)
async def stop(id: int, studio: Opened) -> None:
    studio.drop(id)


@router.get("/host/sounds/{key}")
async def sound(key: str, studio: Opened) -> Response:
    """만드는 중이면 다 될 때까지 기다린다. 긴 말의 뒤쪽은 앞쪽을 말하는 동안 만든다."""
    sounds = studio.sounds
    found = await sounds.wait(key) if sounds else None
    if found is None:
        raise HTTPException(404, "없는 소리")
    return Response(found.data, media_type="audio/mpeg")
