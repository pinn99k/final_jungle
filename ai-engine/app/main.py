"""AI 엔진 서버. 기능마다 파일을 나누고 여기서 붙인다."""

import os
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import uvicorn
from fastapi import FastAPI

from app import product_models, product_qa, product_screening, speech, timeline
from app.inquiry_voice import router as inquiry_voice_router


@asynccontextmanager
async def lifespan(_: FastAPI) -> AsyncIterator[None]:
    product_models.prepare()
    yield


app = FastAPI(title="AI 엔진", lifespan=lifespan)
app.include_router(product_screening.router)
app.include_router(product_qa.router)
app.include_router(speech.router)
app.include_router(timeline.router)
app.include_router(product_models.router)
app.include_router(inquiry_voice_router)


# 로드밸런서와 배포 확인이 /stt-health를 부른다. 주소를 바꾸면 배포가 실패한다.
@app.get("/health")
@app.get("/stt-health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "ai-engine"}


if __name__ == "__main__":
    uvicorn.run(
        app,
        host="0.0.0.0",
        port=int(os.environ.get("AI_ENGINE_PORT") or 8000),
        # 표를 확인하기 전에도 메시지를 받으므로 크기를 작게 막는다. 소리 한 조각은 3,200바이트다.
        ws_max_size=16 * 1024,
    )
