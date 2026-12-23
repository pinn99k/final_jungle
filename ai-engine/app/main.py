"""AI 엔진 서버. 지금은 헬스체크와 결과 전송 준비만 한다(ADR-0005, ADR-0009)."""

import asyncio
import logging
import os
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import uvicorn
from fastapi import FastAPI

from .hub import Hub, Settings


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    app.state.hub = hub = app.state.hub or Hub(Settings.from_env())
    yield
    await asyncio.to_thread(hub.close)
    app.state.hub = None


app = FastAPI(title="AI 엔진", lifespan=lifespan)
app.state.hub = None


@app.get("/health")
@app.get("/stt-health")
def build_health_payload() -> dict[str, object]:
    """로드밸런서와 컨테이너의 헬스체크. 켜져 있으면 늘 200이고 상태는 내용에 적는다."""
    hub: Hub | None = app.state.hub
    return {"status": "ok", "service": "ai-engine", **(hub.health() if hub else {})}


def run() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    uvicorn.run(
        app,
        host="0.0.0.0",
        port=int(os.environ.get("AI_ENGINE_PORT") or 8000),
        access_log=False,
    )


if __name__ == "__main__":
    run()
