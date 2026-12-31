"""상품 사진을 공개하기 전에 검사한다. 보류 사유는 정해진 값으로만 돌려준다."""

import base64
import hmac
import json
import logging
import os

import boto3
from botocore.config import Config
from fastapi import APIRouter, HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field, TypeAdapter
from starlette.concurrency import run_in_threadpool

from app.product_policy import Verdict, instructions, output_format

router = APIRouter()
log = logging.getLogger(__name__)
MODEL = "global.amazon.nova-2-lite-v1:0"


class Listing(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, hide_input_in_errors=True)
    name: str = Field(min_length=1, max_length=100)
    kind: str = Field(min_length=1, max_length=100)
    firstImageIndex: int = Field(ge=0, le=5, multiple_of=5)
    description: str | None = Field(max_length=5000)
    images: list[str] = Field(min_length=1, max_length=5)


class Report(BaseModel):
    model_config = ConfigDict(strict=True)
    verdict: Verdict
    inputTokens: int = Field(gt=0, le=65536)
    outputTokens: int = Field(gt=0, le=32)


def examine(item: Listing) -> Report:
    text = json.dumps(item.model_dump(exclude={"images", "firstImageIndex"}), ensure_ascii=False)
    content = [{"text": text}]
    for index, encoded in enumerate(item.images, start=1):
        photo = base64.b64decode(encoded, validate=True)
        if not photo.startswith(b"\xff\xd8\xff") or len(photo) > 1024 * 1024:
            raise ValueError()
        if len(item.images) > 1:
            content.append({"text": f"사진 {index}"})
        content.append({"image": {"format": "jpeg", "source": {"bytes": photo}}})
    content.append({"text": output_format(len(item.images))})
    client = boto3.session.Session().client(
        "bedrock-runtime",
        region_name="ap-northeast-2",
        config=Config(connect_timeout=2, read_timeout=7, retries={"total_max_attempts": 1}),
    )
    result = client.converse(
        modelId=MODEL,
        system=[{"text": instructions(item.firstImageIndex)}],
        messages=[{"role": "user", "content": content}],
        inferenceConfig={"temperature": 0, "maxTokens": 32},
    )
    message = result["output"]["message"]
    if result["stopReason"] != "end_turn" or message["role"] != "assistant":
        raise ValueError()
    (block,) = message["content"]
    if set(block) != {"text"}:
        raise ValueError()
    codes = block["text"].split(",")
    if len(codes) != len(item.images):
        raise ValueError()
    verdicts = TypeAdapter(list[Verdict]).validate_python([code.strip() for code in codes])
    return Report(
        verdict=next((v for v in verdicts if v != "MATCH"), "MATCH"),
        inputTokens=result["usage"]["inputTokens"],
        outputTokens=result["usage"]["outputTokens"],
    )


@router.post("/internal/product-screening", include_in_schema=False)
async def screen(request: Request) -> Report:
    token = os.getenv("PRODUCT_SCREENING_TOKEN", "")
    if os.getenv("PRODUCT_SCREENING_ENABLED") != "true" or len(token) < 32:
        raise HTTPException(503)
    auth = request.headers.get("authorization", "")
    if not hmac.compare_digest(auth.encode(), ("Bearer " + token).encode()):
        raise HTTPException(403)
    try:
        body = bytearray()
        async for part in request.stream():
            # 1MB 사진 다섯 장을 Base64로 보내는 크기와 글자 여유분.
            if len(body) + len(part) > 7 * 1024 * 1024:
                raise ValueError()
            body.extend(part)
        item = Listing.model_validate_json(bytes(body))
    except ValueError:
        raise HTTPException(400) from None
    try:
        return await run_in_threadpool(examine, item)
    except Exception:
        log.warning("상품 검수 실패")
        raise HTTPException(502) from None
