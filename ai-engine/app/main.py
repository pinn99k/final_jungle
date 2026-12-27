"""AI 엔진 서버. 기능마다 파일을 나누고 여기서 붙인다."""

import os

import uvicorn
from fastapi import FastAPI

from app import embeddings, tag_suggestions

app = FastAPI(title="AI 엔진")
app.include_router(embeddings.router)
app.include_router(tag_suggestions.router)


# 로드밸런서와 배포 확인이 /stt-health를 부른다. 주소를 바꾸면 배포가 실패한다.
@app.get("/health")
@app.get("/stt-health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "ai-engine"}


if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=int(os.environ.get("AI_ENGINE_PORT") or 8000))
