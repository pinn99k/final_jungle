"""시험용. 진행자와 같은 AI(Ollama Cloud)가 물어볼 것과 대본을 쓴다 (#322).

AWS 권한이 없는 PC에서 진짜 대본으로 방송해 보려고 둔다. 하루 상한은 진행자와 함께 쓴다.
"""

import json
import logging
import time
from collections.abc import Callable
from typing import Any

import httpx2
from pydantic import BaseModel, ValidationError

from app import prompts
from app.budget import DailyBudget, OverBudget
from app.claims import values_of, without_wrong_examples
from app.host.answer import parse
from app.host.ollama import SERVER, Settings, cost, purse, settings
from app.scripts import (
    EventLines,
    Material,
    Question,
    Questions,
    Script,
    Story,
    WriterFailure,
    never,
)

log = logging.getLogger("uvicorn.error")

# 임시. 넘으면 답이 잘려 버린다.
ASK_MAX_TOKENS = 2_000
WRITE_MAX_TOKENS = 16_000

# 임시. 백엔드가 기다리는 1분과 5분(AiWriter.java)보다 짧아야, 아무도 받지 않는 답을 만들지 않는다.
ASK_SECONDS = 50.0
WRITE_SECONDS = 280.0

# 한 이야기의 예시를 모두 더한 길이. 백엔드의 AiScript.java와 같다.
MAX_EXAMPLES = 400
PRICE = "{가격}"

# Ollama Cloud는 정한 모양으로만 답하게 하는 기능이 없어 글로 부탁한다 (2026-12-31 docs.ollama.com).
SHAPE = "\n# 답의 모양\n아래 모양의 JSON 하나만 적는다. 앞뒤에 다른 말을 붙이지 않는다.\n"


def load() -> "OllamaWriter":
    given = settings()
    if given is None:
        raise LookupError("SCRIPT_WRITER=ollama인데 키, 모델, 하루 상한이 다 있지 않음")
    return OllamaWriter(given, httpx2.Client(), purse(given.daily_usd))


class OllamaWriter:
    def __init__(self, given: Settings, client: httpx2.Client, budget: DailyBudget) -> None:
        self._given = given
        self._client = client
        self._budget = budget

    def ask(self, material: Material) -> Questions:
        answer = self._send(prompts.QUESTIONS, material, Questions, ASK_MAX_TOKENS, ASK_SECONDS)
        return read_questions(answer, material)

    def write(self, material: Material, stopped: Callable[[], bool] = never) -> Script:
        answer = self._send(
            prompts.SCRIPT, material, Script, WRITE_MAX_TOKENS, WRITE_SECONDS, stopped
        )
        return without_wrong_examples(read_script(answer, material), material)

    def _send(
        self,
        system: str,
        material: Material,
        answer: type[BaseModel],
        max_tokens: int,
        seconds: float,
        stopped: Callable[[], bool] = never,
    ) -> dict:
        if stopped():
            raise WriterFailure("그만두라고 함")
        model = self._given.host_model
        system += SHAPE + json.dumps(answer.model_json_schema(), ensure_ascii=False)
        given = material.model_dump_json(by_alias=True)
        # 글자 하나를 토큰 하나로 쳐서 넉넉히 잡는다.
        most = cost(model, len(system) + len(given), 0, max_tokens)
        try:
            day = self._budget.reserve(most)
        except OverBudget as error:
            raise WriterFailure(f"하루 상한에 닿음: {error}") from error
        started = time.monotonic()
        text, last = "", {}
        try:
            # 몇 분 동안 아무것도 오지 않으면 가는 길에서 끊길 수 있어 쓰는 대로 받는다.
            with self._client.stream(
                "POST",
                f"{SERVER}/api/chat",
                headers={"Authorization": f"Bearer {self._given.key}"},
                json={
                    "model": model,
                    "stream": True,
                    "think": False,
                    "options": {"num_predict": max_tokens},
                    "messages": [
                        {"role": "system", "content": system},
                        {"role": "user", "content": given},
                    ],
                },
                timeout=min(seconds, 60.0),
            ) as response:
                if response.status_code != 200:
                    if response.status_code < 500:
                        self._budget.settle(day, most, 0)  # 답을 만들기 전에 돌려보낸 것이다
                    raise WriterFailure(f"AI의 응답 {response.status_code}")
                for line in response.iter_lines():
                    if stopped():
                        # 연결을 끊으면 그만 쓴다. 그때까지 받은 글도 글자 하나를 토큰 하나로 친다.
                        self._budget.settle(
                            day, most, cost(model, len(system) + len(given), 0, len(text))
                        )
                        raise WriterFailure("그만두라고 함")
                    if time.monotonic() - started > seconds:
                        raise WriterFailure("AI가 제때 다 쓰지 못함")
                    if line.strip():
                        last = json.loads(line)
                        text += last["message"]["content"]
        except (httpx2.HTTPError, ValueError, KeyError, TypeError) as error:
            raise WriterFailure(f"AI가 답하지 않음: {type(error).__name__}") from error
        read, wrote = last.get("prompt_eval_count") or 0, last.get("eval_count") or 0
        if read:
            hit = last.get("prompt_eval_cached_count") or 0
            self._budget.settle(day, most, cost(model, read, hit, wrote))
        log.info(
            "대본을 쓰는 AI의 답: %s, %.0f초, 토큰 %d/%d, %s",
            answer.__name__,
            time.monotonic() - started,
            read,
            wrote,
            last.get("done_reason"),
        )
        if last.get("done_reason") != "stop":
            raise WriterFailure(f"답이 끝까지 오지 않음: {last.get('done_reason')}")
        found = parse(text)
        if found is None:
            raise WriterFailure("답이 JSON이 아님")
        return found


def rows(x: Any) -> list[dict]:
    return [each for each in x if isinstance(each, dict)] if isinstance(x, list) else []


def words(x: Any, longest: int) -> list[str]:
    """너무 긴 것은 자르지 않고 뺀다. 자르면 말이 끊긴다."""
    found = [each.strip() for each in x if isinstance(each, str)] if isinstance(x, list) else []
    return [each for each in found if 0 < len(each) <= longest]


def keep[T: BaseModel](kind: type[T], row: dict) -> T | None:
    """모양이 틀린 것 하나 때문에 돈을 들여 처음부터 다시 쓰게 하지 않는다."""
    try:
        return kind.model_validate(row)
    except ValidationError:
        return None


def read_questions(answer: dict, material: Material) -> Questions:
    products = {None, *(product.id for product in material.products)}
    found = [
        question
        for row in rows(answer.get("questions"))
        if (question := keep(Question, row)) and question.product_id in products
    ]
    return Questions(questions=found[:10])


def read_script(answer: dict, material: Material) -> Script:
    products = [product.id for product in material.products]
    known = {*values_of(material), *(f"p{id}.price" for id in products)}
    stories = [
        story
        for row in rows(answer.get("stories"))
        if (story := read_story(row, products, known)) is not None
    ]
    # 꼭 할 말이라고 적는 것을 잊었으면 그 말을 하는 이야기를 찾아 적는다. 없으면 버린다.
    mark(stories, "ai", lambda story: any("AI" in each for each in story.examples))
    for id in products:
        mark(
            stories,
            "price",
            lambda story, id=id: (
                story.product_id == id and any(PRICE in each for each in story.examples)
            ),
            lambda story, id=id: story.product_id == id,
        )
    order = answer["order"] if isinstance(answer.get("order"), list) else products
    events = {
        event.event: event
        for row in rows(answer.get("events"))
        if (event := keep(EventLines, {**row, "examples": words(row.get("examples"), 400)[:20]}))
    }
    try:
        return Script(
            plan=(words([answer.get("plan")], 4_000) or ["고른 순서대로 소개해요."])[0][:400],
            order=[id for id in order if id in products][:50],
            worries=words(answer.get("worries"), 60)[:10],
            stories=stories[:300],
            events=list(events.values()),
        )
    except ValidationError as error:
        raise WriterFailure("쓸 수 있는 이야기가 없음") from error


def read_story(row: dict, products: list[int], known: set[str]) -> Story | None:
    product = row.get("product_id", row.get("productId"))
    if product is not None and product not in products:
        return None
    given = words(row.get("facts"), 200)
    facts = [each for each in given if each in known]
    if given and not facts:
        return None  # 근거를 지어냈다
    examples: list[str] = []
    for each in words(row.get("examples"), MAX_EXAMPLES)[:4]:
        if PRICE in each and product is None:
            continue
        if len("\n".join([*examples, each])) <= MAX_EXAMPLES:
            examples.append(each)
    must = row.get("must") if isinstance(row.get("must"), list) else []
    return keep(
        Story,
        {
            "product_id": product,
            "topic": row.get("topic"),
            "must": [each for each in ("ai", "price", "size") if each in must],
            "facts": facts,
            "when": words(row.get("when"), 400)[:5],
            "examples": examples,
        },
    )


def mark(
    stories: list[Story],
    must: str,
    fits: Callable[[Story], bool],
    among: Callable[[Story], bool] = lambda story: True,
) -> None:
    if any(must in story.must and among(story) for story in stories):
        return
    for i, story in enumerate(stories):
        if fits(story):
            stories[i] = story.model_copy(update={"must": [*story.must, must]})
            return
    raise WriterFailure(f"꼭 할 말이 없음: {must}")
