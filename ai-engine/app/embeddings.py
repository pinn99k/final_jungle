"""말을 뜻을 비교할 숫자(임베딩)로 바꾼다. 검색이 사전에 없는 말을 만났을 때 쓴다 (#181)."""

import logging
import os
import threading
import time
from functools import lru_cache
from pathlib import Path
from typing import Annotated, Protocol

import numpy as np
from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, Field

log = logging.getLogger("uvicorn.error")

# 모델이나 계산 방법을 바꾸면 이름도 바꾼다. 백엔드가 이름을 보고 저장한 숫자를 다시 만든다.
MODEL = "bge-m3-int8"
DEFAULT_DIR = "/models/bge-m3"
MAX_TOKENS = 64


class Embedder(Protocol):
    def embed(self, texts: list[str]) -> np.ndarray:
        """말마다 한 줄. 줄의 길이는 1이라 두 줄을 곱해 더하면 유사도다."""


class BgeM3:
    def __init__(self, folder: Path) -> None:
        # 무거운 패키지라 뜻 비교를 처음 쓸 때 연다.
        import onnxruntime
        from tokenizers import Tokenizer

        options = onnxruntime.SessionOptions()
        # 요청 하나가 CPU를 모두 잡으면 다른 AI 기능이 늦어진다.
        options.intra_op_num_threads = 1
        self._session = onnxruntime.InferenceSession(
            str(folder / "model.onnx"), options, providers=["CPUExecutionProvider"]
        )
        self._tokenizer = Tokenizer.from_file(str(folder / "tokenizer.json"))
        self._tokenizer.enable_truncation(MAX_TOKENS)

    def embed(self, texts: list[str]) -> np.ndarray:
        # 한꺼번에 넣으면 줄여 둔 모델(int8)이 함께 넣은 말에 따라 조금 다른 숫자를 낸다.
        # 같은 말의 유사도가 0.98까지 내려가 기준(0.75)이 흔들리므로 하나씩 넣는다.
        return np.stack([self._embed_one(text) for text in texts])

    def _embed_one(self, text: str) -> np.ndarray:
        ids = np.array([self._tokenizer.encode(text).ids], dtype=np.int64)
        given = {"input_ids": ids, "attention_mask": np.ones_like(ids)}
        # bge-m3는 첫 자리의 숫자가 글 전체의 뜻이다.
        first = self._session.run(None, given)[0][0, 0]
        return first / np.linalg.norm(first)


# 여는 중에 요청이 겹치면 두 번 열려 메모리를 두 배로 쓴다.
_opening = threading.Lock()


@lru_cache(maxsize=1)
def load_embedder() -> Embedder:
    """처음 부를 때 한 번만 연다. 메모리를 1GB쯤 써서, 부르지 않는 서버에서는 열지 않는다."""
    started = time.monotonic()
    embedder = BgeM3(Path(os.environ.get("EMBEDDING_MODEL_DIR") or DEFAULT_DIR))
    log.info("임베딩 모델을 %.1f초 만에 엶", time.monotonic() - started)
    return embedder


class EmbeddingRequest(BaseModel):
    texts: list[Annotated[str, Field(min_length=1, max_length=100)]] = Field(max_length=64)


class EmbeddingResponse(BaseModel):
    model: str
    vectors: list[list[float]]


router = APIRouter()


@router.post("/embeddings")
def embeddings(request: EmbeddingRequest) -> EmbeddingResponse:
    try:
        # 백엔드가 1분마다 보내는 빈 요청에 미리 열어, 첫 손님이 기다리지 않게 한다.
        with _opening:
            embedder = load_embedder()
    except Exception as error:
        # 모델 파일이 없는 개발 PC에서도 서버는 켜져 있어야 한다.
        log.warning("임베딩 모델을 열지 못함: %s", type(error).__name__)
        raise HTTPException(status_code=503, detail="임베딩 모델을 열지 못했습니다.") from error
    vectors = embedder.embed(request.texts).tolist() if request.texts else []
    return EmbeddingResponse(model=MODEL, vectors=vectors)
