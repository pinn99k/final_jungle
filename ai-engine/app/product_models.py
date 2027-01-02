"""상품 등록과 방송 준비에서 호출하는 내부 3D 미리보기."""

import base64
import binascii
import logging
import threading
from pathlib import Path

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, Field

router = APIRouter()
log = logging.getLogger("uvicorn.error")
WEIGHTS = Path(__file__).resolve().parents[1] / "models" / "instant_nerf_large.ckpt"
MAX_BYTES = 1024 * 1024
_running = threading.Lock()


class Photos(BaseModel):
    silhouette: bool = False
    images: list[str] = Field(min_length=3, max_length=4)


class Preview(BaseModel):
    model: str


class InvalidPhoto(ValueError):
    pass


def _jpeg(value: str) -> bytes:
    if len(value) > 4 * ((MAX_BYTES + 2) // 3):
        raise InvalidPhoto
    try:
        data = base64.b64decode(value, validate=True)
    except (ValueError, binascii.Error) as error:
        raise InvalidPhoto from error
    if len(data) > MAX_BYTES or not data.startswith(b"\xff\xd8\xff"):
        raise InvalidPhoto
    return data


def prepare() -> None:
    # 시연 전용 패키지와 가중치는 선택 사항이다. 다른 기능의 기동을 막지 않는다.
    if not WEIGHTS.is_file():
        return
    try:
        from app.instant_nerf import load_model

        load_model(WEIGHTS)
    except Exception as error:
        log.warning("상품 3D 사전 준비 실패: %s", type(error).__name__)


def _generate(images: list[bytes]) -> bytes:
    # 시연 PC에만 있는 패키지와 가중치가 없어도 기존 엔진은 기동한다.
    if not WEIGHTS.is_file():
        raise FileNotFoundError
    from app.instant_nerf import reconstruct

    return reconstruct(images, WEIGHTS)


@router.post("/product-models")
def product_models(request: Photos) -> Preview:
    # 대기 중인 사진을 쌓거나 모델을 두 번 열어 메모리가 모자라지 않게 한다.
    if not _running.acquire(blocking=False):
        raise HTTPException(status_code=503, detail="다른 상품을 만드는 중입니다.")
    try:
        images = [_jpeg(value) for value in request.images]
        if request.silhouette:
            from app.photo_fusion import silhouette

            model = silhouette(images)
        else:
            model = _generate(images)
        if not model.startswith(b"glTF") or len(model) > MAX_BYTES:
            raise ValueError("3D 파일 형식 또는 크기 오류")
        return Preview(model=base64.b64encode(model).decode("ascii"))
    except InvalidPhoto as error:
        raise HTTPException(status_code=422, detail="상품 사진을 확인해 주세요.") from error
    except Exception as error:
        log.warning("상품 3D 생성 실패: %s", type(error).__name__)
        raise HTTPException(status_code=503, detail="3D를 만들지 못했습니다.") from error
    finally:
        _running.release()
