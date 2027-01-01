"""솔이의 말을 쓰는 AI를 부른다. 지금은 Ollama Cloud이고, 키는 서버 설정으로만 받는다."""

import asyncio
import json
import logging
import math
import os
import re
import time
from collections import Counter
from collections.abc import Callable
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

import httpx2

from app.budget import DailyBudget, OverBudget
from app.host.compat import Obj

log = logging.getLogger("uvicorn.error")

SERVER = "https://ollama.com"

# 백만 토큰에 달러: 넣기, 저장된 넣기, 받기 (2026-12-30 ollama.com/pricing)
PRICE = {"gemma4:31b": (0.14, 0.05, 0.4), "kimi-k3.1-pro": (2.0, 0.2, 10.0)}

LONGEST = 1200  # 답 하나의 길이 상한(토큰)
AT_ONCE = 3  # 한꺼번에 부를 수 있는 수 (2026-12-30 ollama.com/pricing)
SECONDS = 60.0  # 답 하나를 기다리는 시간


class HostFailure(Exception):
    """부르지 못했다. code가 not_granted면 다시 부르지 않고 방송을 멈춘다."""

    def __init__(self, message: str, code: str = "unknown") -> None:
        super().__init__(message)
        self.code = code


@dataclass(frozen=True)
class Settings:
    key: str
    host_model: str
    bot_model: str
    daily_usd: float


def settings() -> Settings | None:
    """키, 모델, 하루 상한이 다 적혀 있어야 진짜로 부른다. 하나라도 없으면 None."""
    key = os.environ.get("OLLAMA_API_KEY", "")
    host = os.environ.get("AI_HOST_MODEL", "")
    bot = os.environ.get("AI_HOST_BOT_MODEL", "") or host
    try:
        daily = float(os.environ.get("AI_HOST_DAILY_USD") or 0)
    except ValueError:
        daily = 0.0
    if not key or host not in PRICE or bot not in PRICE or not 0 < daily < math.inf:
        return None
    return Settings(key, host, bot, daily)


@lru_cache(maxsize=1)
def purse(daily_usd: float) -> DailyBudget:
    """방송과 대본이 함께 쓰는 하루 상한. AI_SPENT_FILE을 적으면 껐다 켜도 이어서 센다."""
    file = os.environ.get("AI_SPENT_FILE")
    return DailyBudget(daily_usd, file=Path(file) if file else None)


def cost(model: str, read: int, hit: int, wrote: int) -> float:
    fresh, saved, out = PRICE[model]
    return ((read - hit) * fresh + hit * saved + wrote * out) / 1e6


class Ollama:
    """여러 방송이 하나를 함께 쓴다. 자리와 하루 상한이 서버에 하나이기 때문이다."""

    def __init__(
        self,
        given: Settings,
        client: httpx2.AsyncClient,
        seconds: float = SECONDS,
        budget: DailyBudget | None = None,
    ) -> None:
        self._given = given
        self._client = client
        self._seconds = seconds
        self._budget = budget or DailyBudget(given.daily_usd)
        self._seats = asyncio.Semaphore(AT_ONCE)

    async def ask(self, role: str, fixed: str, prompt: str) -> str:
        """취소하면 연결도 끊는다. 자리를 기다리다 취소되면 부르지 않는다."""
        model = self._given.host_model if role == "host" else self._given.bot_model
        async with self._seats:
            return await self._send(model, role, fixed, prompt)

    async def _send(self, model: str, role: str, fixed: str, prompt: str) -> str:
        # 글자 하나를 토큰 하나로 쳐서 넉넉히 잡는다. 값을 모른 채 끝난 부름은 이만큼 나간 것으로 센다.
        most = cost(model, len(fixed) + len(prompt), 0, LONGEST)
        try:
            day = self._budget.reserve(most)
        except OverBudget as error:
            raise HostFailure(f"하루 상한에 닿음: {error}", "not_granted") from error
        started = time.monotonic()
        try:
            async with asyncio.timeout(self._seconds):
                response = await self._client.post(
                    f"{SERVER}/api/chat",
                    headers={"Authorization": f"Bearer {self._given.key}"},
                    json={
                        "model": model,
                        "stream": False,
                        "think": False,
                        "options": {"num_predict": LONGEST},
                        "messages": [
                            {"role": "system", "content": fixed},
                            {"role": "user", "content": prompt},
                        ],
                    },
                    timeout=None,
                )
        except httpx2.ConnectError as error:
            self._budget.settle(day, most, 0)  # 서버에 닿지 못해 돈이 나갔을 리 없다
            raise HostFailure("AI 서버에 닿지 못함") from error
        except (httpx2.HTTPError, TimeoutError) as error:
            raise HostFailure(f"AI가 답하지 않음: {type(error).__name__}") from error
        if response.status_code != 200:
            code = response.status_code
            if code < 500:
                self._budget.settle(day, most, 0)  # 답을 만들기 전에 돌려보낸 것이다
            again = "rate_limited" if code == 429 else "unknown"
            raise HostFailure(
                f"AI의 응답 {code}", again if code in (408, 429) or code >= 500 else "not_granted"
            )
        try:
            body = response.json()
            text = body["message"]["content"]
            read = int(body.get("prompt_eval_count") or 0)
            hit = int(body.get("prompt_eval_cached_count") or 0)
            wrote = int(body.get("eval_count") or 0)
        except (ValueError, KeyError, TypeError) as error:
            raise HostFailure("AI의 답이 약속한 모양이 아님") from error
        if not isinstance(text, str):
            raise HostFailure("AI의 답이 약속한 모양이 아님")
        if read:
            self._budget.settle(day, most, cost(model, read, hit, wrote))
        log.info(
            "솔이의 AI 답: %s, %.1f초, 토큰 %d(저장된 것 %d)/%d, %s",
            role,
            time.monotonic() - started,
            read,
            hit,
            wrote,
            "길어서 잘림" if body.get("done_reason") == "length" else "다 옴",
        )
        return text


class Pretend:
    """AI를 부르지 않거나 못 부를 때 대신한다. 화면에 보이는 상품의 예시를 차례로 말하고, 채팅은 모두 모르는 물음으로 정리한다."""

    def __init__(self, stories: Obj, product: Callable[[str], int | None]) -> None:
        self._product = product  # 이름으로 상품 번호를 찾는다
        self._said: dict[int | None, list[str]] = {}
        self._first: list[str] = []
        self._last: list[str] = []
        for story in stories.stories:
            when = " ".join(story.when)
            if "켰을 때" in when:
                self._first.extend(story.examples)
            elif "끝낼 때" in when:
                self._last.extend(story.examples)
            else:
                self._said.setdefault(story.productId, []).extend(story.examples)
        self._turn: Counter[int | str | None] = Counter()

    def _next(self, product: int | None) -> list[str]:
        """상품의 말을 두 번 할 때마다 상품과 상관없는 말을 한 번 섞는다."""
        self._turn["모두"] += 1
        own, shared = self._said.get(product, []), self._said.get(None, [])
        if not own or shared and self._turn["모두"] % 3 == 0:
            product, own = None, shared
        if not own:
            return ["지금은 연습 방송이에요."]
        self._turn[product] += 1
        return [own[(self._turn[product] - 1) % len(own)]]

    async def ask(self, role: str, fixed: str, prompt: str) -> str:
        if role == "host":
            shown = re.search(r"화면에 보이는 상품: (.+)", prompt)
            say = self._next(self._product(shown[1].strip()) if shown else None)
            if "방송을 연다" in prompt:
                say = self._first[:1] + say
            elif "방송을 마무리한다" in prompt and self._last:
                say = self._last[:1]
            return json.dumps({"say": say}, ensure_ascii=False)
        ids = re.findall(r"^(\S+) .*?: ", prompt.partition("[새 채팅]")[2], re.MULTILINE)
        return json.dumps(
            {
                "chats": [{"id": i, "topic": f"n{i}"} for i in ids],
                "topics": [
                    {"id": f"n{i}", "label": "손님의 글", "kind": "사담", "answer": None}
                    for i in ids
                ],
            },
            ensure_ascii=False,
        )
