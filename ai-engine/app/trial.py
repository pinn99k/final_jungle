"""시험 방송을 켤 수 있는지 알려 준다 (#315). 키는 있는지만 말하고 값은 말하지 않는다."""

import os

from fastapi import APIRouter, Request
from pydantic import BaseModel, Field

from app.host.ollama import PRICE, cost, purse, settings

# 임시. 시험 한 번(대본 하나와 5분 방송)에 넣는 글과 받는 글을 넉넉히 잡은 토큰.
# 이만큼 쓸 돈이 남지 않았으면 켜지 않는다. 켜 놓고 도중에 끊기는 것보다 낫다.
READ, WROTE = 80_000, 20_000


class Ready(BaseModel):
    """missing은 빠진 것이다: writer, key, model, cap, voice, money. 비어 있으면 켤 수 있다."""

    missing: list[str]
    spent_usd: float = Field(serialization_alias="spentUsd")
    limit_usd: float = Field(serialization_alias="limitUsd")
    fake_voice: bool = Field(serialization_alias="fakeVoice")


router = APIRouter()


@router.get("/trial")
def ready(request: Request) -> Ready:
    missing = []
    if os.environ.get("SCRIPT_WRITER") != "ollama":
        missing.append("writer")  # 대본도 같은 하루 상한에 들어야 한다
    if not os.environ.get("OLLAMA_API_KEY"):
        missing.append("key")
    host = os.environ.get("AI_HOST_MODEL")
    if host not in PRICE or (os.environ.get("AI_HOST_BOT_MODEL") or host) not in PRICE:
        missing.append("model")
    given = settings()
    if given is None and "key" not in missing and "model" not in missing:
        missing.append("cap")
    spent = purse(given.daily_usd).used() if given else 0.0
    limit = given.daily_usd if given else 0.0
    opening = request.app.state.studio
    if not opening.done() or opening.exception() or opening.result().sounds is None:
        missing.append("voice")
    if given and limit - spent < cost(given.host_model, READ, 0, WROTE):
        missing.append("money")
    return Ready(
        missing=missing,
        # 적어 둔 파일을 읽지 못하면 끝없는 수가 된다. JSON으로 보낼 수 없어 상한까지만 적는다.
        spent_usd=min(spent, limit),
        limit_usd=limit,
        fake_voice=os.environ.get("HOST_VOICE") == "fake",
    )
