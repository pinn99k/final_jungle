"""AI 엔진 서버. 기능마다 파일을 나누고 여기서 붙인다."""

import os

import uvicorn
from fastapi import FastAPI

from app import embeddings, product_qa, product_screening, speech, timeline

app = FastAPI(title="AI 엔진")
app.include_router(embeddings.router)
app.include_router(product_screening.router)
app.include_router(product_qa.router)
app.include_router(speech.router)
app.include_router(timeline.router)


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
