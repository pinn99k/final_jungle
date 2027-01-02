"""AI 엔진에 설치된 한국어 음성으로 대본 한 줄을 읽는다."""

import base64
import io
import logging
import os
import subprocess
import sys
import tempfile
import threading
import wave
from pathlib import Path

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel

router = APIRouter()
MAX_CHARS = 80
MAX_BYTES = 4 * 1024 * 1024
_powershell = Path(os.environ.get("SystemRoot", r"C:\Windows")) / (
    "System32/WindowsPowerShell/v1.0/powershell.exe"
)
_script = Path(__file__).with_suffix(".ps1")
_running = threading.Lock()
log = logging.getLogger("uvicorn.error")


class VoiceUnavailable(RuntimeError):
    """음성을 만들 수 없어 미리보기와 방송 시작을 중단한다."""


class Line(BaseModel):
    text: str


class Voice(BaseModel):
    audio: str


def _valid_wav(data: bytes) -> bool:
    if not 44 < len(data) <= MAX_BYTES or int.from_bytes(data[4:8], "little") != len(data) - 8:
        return False
    try:
        with wave.open(io.BytesIO(data), "rb") as audio:
            frames = audio.getnframes()
            size = frames * audio.getnchannels() * audio.getsampwidth()
            return (
                audio.getnchannels() in (1, 2)
                and audio.getsampwidth() == 2
                and 8000 <= audio.getframerate() <= 48000
                and 0 < size <= len(data)
                and len(audio.readframes(frames)) == size
            )
    except (EOFError, wave.Error):
        return False


def _render(text: str) -> bytes:
    # 대사는 명령행과 로그에 남기지 않고 표준 입력으로만 보낸다.
    options = dict(input=text.encode("utf-8"), stderr=subprocess.DEVNULL, timeout=15, check=True)
    if sys.platform == "win32":
        return subprocess.run(
            [str(_powershell), "-NoProfile", "-NonInteractive", "-File", str(_script)],
            stdout=subprocess.PIPE,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            **options,
        ).stdout

    # eSpeak NG는 표준 출력에 쓸 때 WAV 길이를 확정하지 않는다. 임시 파일을 닫은 뒤 읽는다.
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / "line.wav"
        subprocess.run(
            ["espeak-ng", "-v", "ko", "-b", "1", "--stdin", "-w", str(path)],
            stdout=subprocess.DEVNULL,
            **options,
        )
        with path.open("rb") as audio:
            return audio.read(MAX_BYTES + 1)


def synthesize(text: str) -> bytes:
    if (
        not isinstance(text, str)
        or not 1 <= len(text) <= MAX_CHARS
        or not text.strip()
        or not text.isprintable()
    ):
        raise ValueError(f"대본은 한 줄에 1~{MAX_CHARS}자로 적어 주세요.")
    if not _running.acquire(blocking=False):
        raise VoiceUnavailable("다른 대사를 읽고 있습니다.")
    try:
        data = _render(text)
        if not _valid_wav(data):
            log.warning("한국어 음성 파일 형식 오류 (크기 %d)", len(data))
            raise VoiceUnavailable("음성 파일을 읽을 수 없습니다.")
        return data
    except (OSError, subprocess.SubprocessError) as error:
        log.warning("한국어 음성 합성 실패 (%s)", type(error).__name__)
        raise VoiceUnavailable("AI 엔진의 한국어 음성을 확인해 주세요.") from None
    finally:
        _running.release()


@router.post("/presenter-voice")
def presenter_voice(line: Line) -> Voice:
    try:
        audio = synthesize(line.text)
    except ValueError as error:
        raise HTTPException(status_code=422, detail="대본 한 줄을 확인해 주세요.") from error
    except VoiceUnavailable as error:
        raise HTTPException(status_code=503, detail="지금은 음성을 만들 수 없습니다.") from error
    return Voice(audio=base64.b64encode(audio).decode("ascii"))
