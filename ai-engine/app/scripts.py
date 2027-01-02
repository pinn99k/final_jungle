"""AI가 진행할 방송의 대본을 쓴다 (#322).

상품 정보는 백엔드가 모아 보낸다. 여기서는 답의 모양과 말에 든 숫자를 확인한다.
우리 상품과 맞는지는 백엔드가 확인한다.
"""

import logging
import os
from collections import deque
from collections.abc import Callable
from functools import lru_cache
from typing import Annotated, Literal, Protocol

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, Field, StringConstraints

log = logging.getLogger("uvicorn.error")

Text = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=400)]
Label = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60)]


class Fact(BaseModel):
    label: str
    value: str


class Blank(BaseModel):
    """기업이 적지 않은 칸. 고르는 칸이면 고를 수 있는 답이 함께 온다."""

    label: str
    choices: list[str]


class Product(BaseModel):
    id: int
    name: str
    kind: str | None
    price: int
    description: str | None
    features: list[Fact]
    notices: list[Fact]
    blanks: list[Blank]


class Answered(BaseModel):
    """기업에게 물은 것. 기업이 비워 두었으면 answer가 없고, 방송에서 말하지 않는다.

    물어볼 것을 고를 때는 기업이 전에 적은 답만 온다.
    product_id가 없으면 그 기업의 모든 상품에 같은 것이다.
    """

    id: str
    product_id: int | None = Field(alias="productId")
    question: str
    answer: str | None


class Trend(BaseModel):
    """백엔드가 센 요즘 숫자. 순서와 물어볼 것을 정할 때만 보고 대본에 옮기지 않는다."""

    say: str
    source: str


class Material(BaseModel):
    title: str
    company: str
    products: list[Product] = Field(min_length=1, max_length=50)
    trends: list[Trend]
    answers: list[Answered]


class Question(BaseModel):
    product_id: int | None = Field(serialization_alias="productId")
    question: Label


class Questions(BaseModel):
    questions: list[Question] = Field(max_length=10)


class Story(BaseModel):
    """이야기 하나. 할 말을 다 적지 않고, 언제 무엇을 말해도 되는지와 말투 예시만 적는다."""

    product_id: int | None = Field(serialization_alias="productId")
    topic: Label
    # 기업이 뺄 수 없는 말. ai는 AI라고 밝히기다.
    must: list[Literal["ai", "price", "size"]]
    # 말의 근거. p1001.무게는 1001번 상품의 무게, q1은 기업의 답이다.
    facts: list[str]
    when: list[Text] = Field(min_length=1, max_length=5)
    # 가격은 숫자가 아니라 {가격}이라고 적는다. 방송할 때의 가격이 들어간다.
    examples: list[Text] = Field(min_length=1, max_length=4)


class EventLines(BaseModel):
    """방송 중에 일이 생기면 먼저 하는 말. 이름과 빈칸은 백엔드의 AiEvent.java와 같다."""

    event: Literal["SOLD_OUT", "LOW_STOCK", "ORDER_RUSH", "VIEWERS_UP"]
    # 다섯 개를 시키지만, 하나 더 썼다고 대본을 버리지 않는다. 백엔드가 앞의 다섯 개만 쓴다.
    examples: list[Text] = Field(max_length=20)


class Script(BaseModel):
    plan: Text
    # 소개할 순서대로 적은 상품 번호. 빠지거나 모르는 번호는 백엔드가 고친다.
    order: list[int] = Field(max_length=50)
    worries: list[Label] = Field(max_length=10)
    stories: list[Story] = Field(min_length=1, max_length=300)
    # 빠졌거나 틀린 말은 백엔드가 정해 둔 말로 채운다.
    events: list[EventLines] = Field(max_length=10)


class WriterFailure(Exception):
    """쓰지 못했다. 까닭은 기록에 남으므로 사람이 한 말을 적지 않는다."""


def never() -> bool:
    return False


class Writer(Protocol):
    def ask(self, material: Material) -> Questions:
        """손님이 물을 텐데 상품 정보에 없는 것."""

    def write(self, material: Material, stopped: Callable[[], bool] = never) -> Script:
        """기업의 답까지 보고 쓴 대본. 쓰는 대로 받는 모델은 stopped가 참이면 그만 받는다."""


# 화면에서는 가짜인 것이 보여야 하지만, 진행자가 소리 내어 읽지는 않는다(host/voice.py).
FAKE = "(가짜 대본) "


class FakeWriter:
    """돈을 쓰지 않고 화면과 백엔드를 이어 보는 가짜. 받은 정보로 모양만 맞춘다."""

    def ask(self, material: Material) -> Questions:
        first = [(product.id, product.blanks[0]) for product in material.products if product.blanks]
        return Questions(
            questions=[
                Question(product_id=product, question=f"(가짜 질문) {blank.label}?")
                for product, blank in first[:3]
            ]
        )

    def write(self, material: Material, stopped: Callable[[], bool] = never) -> Script:
        stories = [
            Story(
                product_id=None,
                topic="인사",
                must=["ai"],
                facts=[],
                when=["방송을 켰을 때"],
                examples=[f"{FAKE}저는 AI예요."],
            )
        ]
        for product in material.products:
            stories.append(
                Story(
                    product_id=product.id,
                    topic="가격",
                    must=["price"],
                    facts=[f"p{product.id}.price"],
                    when=["이 상품을 처음 꺼낼 때"],
                    examples=[FAKE + "이건 {가격}이에요."],
                )
            )
        for answered in material.answers:
            if answered.answer:
                stories.append(
                    Story(
                        product_id=answered.product_id,
                        topic="사장님의 답",
                        must=[],
                        facts=[answered.id],
                        when=["채팅으로 물었을 때"],
                        examples=[f"{FAKE}사장님이 알려 주셨어요."],
                    )
                )
        # 담은 순서와 다르게 주어, 화면이 AI의 순서를 따르는지 보이게 한다.
        order = [product.id for product in reversed(material.products)]
        return Script(
            plan=f"{FAKE}담은 순서를 뒤집어 소개해요.",
            order=order,
            worries=[],
            stories=stories,
            events=[
                EventLines(event="SOLD_OUT", examples=[FAKE + "{상품}이 다 팔렸어요."]),
                EventLines(event="LOW_STOCK", examples=[FAKE + "{상품}이 {남은 수량}개 남았어요."]),
            ],
        )


@lru_cache(maxsize=1)
def load_writer() -> Writer:
    """SCRIPT_WRITER로 고른다. sonnet과 ollama는 돈이 나간다 (docs/adr.md #322)."""
    name = os.environ.get("SCRIPT_WRITER")
    if name == "fake":
        return FakeWriter()
    if name == "sonnet":
        # 부르지 않는 서버가 AWS 패키지까지 메모리에 올리지 않게 여기서 읽는다.
        from app import sonnet

        return sonnet.load()
    if name == "ollama":
        from app import ollama_writer

        return ollama_writer.load()
    raise LookupError(f"SCRIPT_WRITER={name}")


def writer() -> Writer:
    try:
        return load_writer()
    except LookupError as error:
        log.warning("대본을 쓸 모델이 없음: %s", error)
        raise HTTPException(status_code=503, detail="대본을 쓸 모델이 없습니다.") from error


router = APIRouter(prefix="/scripts")


@router.post("/questions")
def ask(material: Material) -> Questions:
    return answer(writer().ask, material)


# 그만두라고 한 일. 쓰는 일보다 먼저 올 수도 있어 기억해 둔다. 서버 하나의 메모리면 된다.
given_up: deque[str] = deque(maxlen=100)


@router.post("")
def write(material: Material, job: str | None = None) -> Script:
    def stopped() -> bool:
        return job is not None and job in given_up

    return answer(lambda given: writer().write(given, stopped), material)


@router.delete("", status_code=204)
def give_up(job: str) -> None:
    """쓰던 대본을 그만둔다. 시험을 멈춘 뒤에도 몇 분 동안 돈이 나가지 않게 한다."""
    given_up.append(job)


def answer[T](work: Callable[[Material], T], material: Material) -> T:
    """실패하면 502다. 백엔드가 쉬었다가 다시 시키고, 그래도 안 되면 기본 대본을 준다."""
    try:
        return work(material)
    except WriterFailure as error:
        log.warning("대본을 쓰지 못함: %s", error)
        raise HTTPException(status_code=502, detail="AI가 대본을 쓰지 못했습니다.") from error
