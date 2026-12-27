"""Amazon Transcribe 실시간 받아쓰기 (docs/adr.md #206). 다른 곳으로 바꾸려면 이 파일만 고친다."""

import asyncio
import datetime as dt
import hashlib
import hmac
import http.client
import json
import logging
import os
import struct
import zlib
from collections.abc import AsyncIterator
from typing import Any, NamedTuple, Protocol, Self
from urllib.parse import quote

from websockets.asyncio.client import ClientConnection, connect
from websockets.exceptions import ConnectionClosedOK

log = logging.getLogger("uvicorn.error")

SAMPLE_RATE = 16_000
BYTES_PER_S = SAMPLE_RATE * 2  # 16비트, 한 채널
CONNECT_S = 5.0
# Transcribe는 말이 없어도 받은 소리에 1초쯤마다 답한다. 이만큼 답이 없으면 멈춘 것이다.
SILENT_S = 5.0


class Stream(Protocol):
    """받아쓰기 연결 하나."""

    async def send(self, pcm: bytes) -> None: ...

    def results(self) -> AsyncIterator[dict[str, Any]]:
        """들은 글자. 고친 것이 여러 번 온다. 다 받으면 끝나고, 끊기면 오류가 난다."""

    async def finish(self) -> None:
        """보낼 소리가 끝났다고 알린다. 남은 글자가 모두 온 뒤 results가 끝난다."""

    async def close(self) -> None: ...


class TranscribeStream:
    def __init__(self, socket: ClientConnection) -> None:
        self._socket = socket

    @classmethod
    async def open(cls, url: str = "") -> Self:
        if not url:
            url = signed_url(await asyncio.to_thread(credentials), dt.datetime.now(dt.UTC))
        return cls(
            await connect(
                url,
                open_timeout=CONNECT_S,
                close_timeout=1,
                compression=None,
                # Transcribe는 웹소켓의 확인 신호(ping)에 답하지 않아, 물으면 40초에 스스로 끊는다.
                # 멈춘 연결은 SILENT_S로 알아챈다.
                ping_interval=None,
            )
        )

    async def send(self, pcm: bytes) -> None:
        await self._socket.send(encode_event(pcm))

    async def results(self) -> AsyncIterator[dict[str, Any]]:
        while True:
            try:
                message = await asyncio.wait_for(self._socket.recv(), SILENT_S)
            except ConnectionClosedOK:
                return
            headers, body = decode_event(message)
            if headers.get(":message-type") == "exception":
                # AWS가 준 글에는 무엇이 들어 있을지 몰라 종류만 남긴다.
                log.warning("Transcribe가 멈춤: %s", headers.get(":exception-type"))
                raise ConnectionError
            if headers.get(":event-type") == "TranscriptEvent":
                for result in json.loads(body)["Transcript"]["Results"]:
                    yield result

    async def finish(self) -> None:
        await self._socket.send(encode_event(b""))

    async def close(self) -> None:
        await self._socket.close()


class MockStream:
    """AWS를 부르지 않고, 소리 3초마다 정해 둔 말을 하나씩 들은 것으로 친다."""

    SAYS = ("안녕하세요 반갑습니다", "이 패딩은 정말 가벼워요", "색은 두 가지예요")
    EVERY_S = 3

    def __init__(self) -> None:
        self._results: asyncio.Queue[dict[str, Any] | None] = asyncio.Queue()
        self._heard = 0
        self._said = 0

    @classmethod
    async def open(cls) -> Self:
        return cls()

    async def send(self, pcm: bytes) -> None:
        self._heard += len(pcm)
        if self._heard < (self._said + 1) * self.EVERY_S * BYTES_PER_S:
            return
        start = self._said * self.EVERY_S
        words = self.SAYS[self._said % len(self.SAYS)].split()
        items = [
            {"Content": word, "Type": "pronunciation", "StartTime": start, "EndTime": start + 1}
            for word in words
        ]
        self._said += 1
        self._results.put_nowait(
            {"ResultId": str(self._said), "IsPartial": False, "Alternatives": [{"Items": items}]}
        )

    async def results(self) -> AsyncIterator[dict[str, Any]]:
        while (result := await self._results.get()) is not None:
            yield result

    async def finish(self) -> None:
        self._results.put_nowait(None)

    async def close(self) -> None:
        self._results.put_nowait(None)


class Line(NamedTuple):
    start_s: float
    text: str


class Lines:
    """고쳐질 수 있는 글자는 두고, 더 바뀌지 않게 된 글자만 줄로 낸다.

    AWS가 그 말을 확정했을 때, 바뀌지 않는다고 한 단어가 문장 끝까지 왔을 때,
    줄이 시작되고 3초가 지났을 때 가운데 먼저 되는 때에 낸다.
    """

    LONGEST_S = 3.0
    ENDINGS = (".", "?", "!")

    def __init__(self) -> None:
        self._id = ""
        self._items: list[dict[str, Any]] = []
        self._done = 0

    def update(self, result: dict[str, Any]) -> list[Line]:
        if result["ResultId"] != self._id:
            self._id, self._done = result["ResultId"], 0
        self._items = (result.get("Alternatives") or [{}])[0].get("Items", [])
        if not result.get("IsPartial", True):
            return self._cut(len(self._items))
        ends = [
            i + 1
            for i in range(self._done, self._stable_end())
            if self._items[i]["Content"].endswith(self.ENDINGS)
        ]
        return self._cut(ends[-1]) if ends else []

    def tick(self, heard_s: float) -> list[Line]:
        waiting = self._items[self._done :]
        if not waiting or heard_s - waiting[0]["StartTime"] < self.LONGEST_S:
            return []
        return self._cut(self._stable_end())

    def _stable_end(self) -> int:
        end = self._done
        while end < len(self._items) and self._items[end].get("Stable"):
            end += 1
        return end

    def _cut(self, end: int) -> list[Line]:
        items = self._items[self._done : end]
        self._done = max(self._done, end)
        # 앞줄이 나간 뒤에 마침표만 따로 오기도 한다.
        while items and items[0]["Type"] == "punctuation":
            items = items[1:]
        if not items:
            return []
        text = "".join(
            ("" if item["Type"] == "punctuation" else " ") + item["Content"] for item in items
        )
        return [Line(items[0]["StartTime"], text.strip())]


def credentials() -> dict[str, str]:
    """환경 변수의 임시 키. 없으면 EC2 서버에 붙은 역할의 키."""
    env = os.environ
    if env.get("AWS_ACCESS_KEY_ID") and env.get("AWS_SECRET_ACCESS_KEY"):
        return {
            "AccessKeyId": env["AWS_ACCESS_KEY_ID"],
            "SecretAccessKey": env["AWS_SECRET_ACCESS_KEY"],
            "Token": env.get("AWS_SESSION_TOKEN") or "",
        }
    path = "/latest/meta-data/iam/security-credentials/"
    ttl = {"X-aws-ec2-metadata-token-ttl-seconds": "60"}
    seen = {"X-aws-ec2-metadata-token": _metadata("PUT", "/latest/api/token", ttl)}
    role = _metadata("GET", path, seen).split()[0]
    return json.loads(_metadata("GET", path + quote(role), seen))


def _metadata(method: str, path: str, headers: dict[str, str]) -> str:
    """EC2가 자기 서버에만 알려 주는 정보(IMDSv2)를 읽는다."""
    connection = http.client.HTTPConnection("169.254.169.254", timeout=1)
    try:
        connection.request(method, path, headers=headers)
        answer = connection.getresponse()
        if answer.status != 200:
            raise ConnectionError(f"metadata {answer.status}")
        return answer.read().decode()
    finally:
        connection.close()


def signed_url(keys: dict[str, str], now: dt.datetime) -> str:
    """5분 동안 쓸 수 있는 연결 주소(AWS SigV4). 임시 키가 들어 있으니 로그에 남기지 않는다."""
    region = os.environ.get("AWS_REGION") or "ap-northeast-2"
    host = f"transcribestreaming.{region}.amazonaws.com:8443"
    path = "/stream-transcription-websocket"
    at = now.strftime("%Y%m%dT%H%M%SZ")
    scope = f"{at[:8]}/{region}/transcribe/aws4_request"
    query = {
        "X-Amz-Algorithm": "AWS4-HMAC-SHA256",
        "X-Amz-Credential": f"{keys['AccessKeyId']}/{scope}",
        "X-Amz-Date": at,
        "X-Amz-Expires": "300",
        "X-Amz-SignedHeaders": "host",
        "language-code": "ko-KR",
        "media-encoding": "pcm",
        "sample-rate": str(SAMPLE_RATE),
        # 말하는 도중에도 더 바뀌지 않을 단어를 알려 달라고 한다.
        "enable-partial-results-stabilization": "true",
        "partial-results-stability": "high",
    }
    if keys.get("Token"):
        query["X-Amz-Security-Token"] = keys["Token"]
    signed = "&".join(f"{quote(k, safe='')}={quote(v, safe='')}" for k, v in sorted(query.items()))
    empty = hashlib.sha256(b"").hexdigest()
    request = f"GET\n{path}\n{signed}\nhost:{host}\n\nhost\n{empty}"
    digest = hashlib.sha256(request.encode()).hexdigest()
    key = ("AWS4" + keys["SecretAccessKey"]).encode()
    for part in (*scope.split("/"), f"AWS4-HMAC-SHA256\n{at}\n{scope}\n{digest}"):
        key = hmac.digest(key, part.encode(), "sha256")
    return f"wss://{host}{path}?{signed}&X-Amz-Signature={key.hex()}"


# AWS의 이벤트 형식(application/vnd.amazon.eventstream): 길이, 머리글, 내용, 검사값.
def encode_event(pcm: bytes) -> bytes:
    headers = b"".join(
        struct.pack(f">B{len(k)}sBH{len(v)}s", len(k), k, 7, len(v), v)
        for k, v in (
            (b":content-type", b"application/octet-stream"),
            (b":event-type", b"AudioEvent"),
            (b":message-type", b"event"),
        )
    )
    event = struct.pack(">II", 16 + len(headers) + len(pcm), len(headers))
    event += struct.pack(">I", zlib.crc32(event)) + headers + pcm
    return event + struct.pack(">I", zlib.crc32(event))


def decode_event(data: bytes) -> tuple[dict[str, str], bytes]:
    total, size = struct.unpack_from(">II", data)
    if total != len(data):
        raise ValueError("이벤트의 길이가 다르다")
    headers, at, end = {}, 12, 12 + size
    while at < end:
        name_end = at + 1 + data[at]
        kind, length = struct.unpack_from(">BH", data, name_end)
        if kind != 7:  # Transcribe의 머리글은 모두 글자다
            raise ValueError("모르는 머리글")
        value_end = name_end + 3 + length
        headers[data[at + 1 : name_end].decode()] = data[name_end + 3 : value_end].decode()
        at = value_end
    return headers, data[end:-4]
