"""솔이의 소리를 만들어 둔다. 어떤 목소리로 만드는지는 Maker를 갈아 끼워 정한다.

소리를 트는 것은 손님 화면이다. 여기서는 소리의 길이로 언제 말이 끝나는지만 센다.
"""

import asyncio
import hashlib
import io
import logging
import math
import os
import threading
from collections import OrderedDict
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
from typing import Any, Protocol

import numpy as np

from app.host.readable import halves, readable
from app.scripts import FAKE

log = logging.getLogger("uvicorn.error")

# 임시. 이보다 많이 담기면 오래 안 쓴 소리부터 버린다. 6초짜리 소리 하나가 약 50KB다.
KEEP_BYTES = 80 * 1024 * 1024

# 소리를 만들기 전에 길이를 어림할 때 쓰는, 1초에 말하는 글자 수.
LETTERS_PER_SECOND = 6.4


@dataclass(frozen=True)
class Sound:
    key: str
    data: bytes
    seconds: float


class Maker(Protocol):
    """글을 받아 소리(-1~1)와 1초의 칸 수를 돌려준다. 오래 걸려도 된다."""

    name: str

    def make(self, text: str, hurry: bool) -> tuple[np.ndarray, int]: ...


class Hum:
    """목소리가 없는 곳에서 쓰는 가짜. 글자 수만큼 흥얼거려, 소리와 입이 맞는지 볼 수 있다."""

    name = "hum"

    def make(self, text: str, hurry: bool) -> tuple[np.ndarray, int]:
        rate = 24_000
        parts = [np.zeros(int(rate * 0.04))]
        for letter in text:
            long = int(rate / LETTERS_PER_SECOND)
            if not letter.strip(" .,!?~"):
                parts.append(np.zeros(long))
                continue
            t = np.arange(long) / rate
            tone = 180 + ord(letter) % 12 * 12
            parts.append(np.sin(2 * math.pi * tone * t) * np.sin(math.pi * t * rate / long) * 0.3)
        return np.concatenate(parts), rate


class Supertonic:
    """Supertonic 3. 서버의 CPU로 만든다. 급한 말이 오면 미리 만들던 말은 한 단계만 마치고 비켜 준다."""

    def __init__(self, folder: str, voice: str = "F1", threads: int = 1) -> None:
        # 모델이 없는 곳에서도 서버가 켜지게 쓸 때 부른다.
        from supertonic import TTS

        self.name = f"supertonic-3-{voice}"
        self._tts = TTS(model_dir=folder, auto_download=False, intra_op_num_threads=threads)
        self._style = self._tts.get_voice_style(voice)
        self._turn = threading.Condition()
        self._mine = threading.local()
        self._waiting = 0
        self._busy = False
        for part in ("dp_ort", "text_enc_ort", "vector_est_ort", "vocoder_ort"):
            setattr(self._tts.model, part, _Step(getattr(self._tts.model, part), self))

    def step(self, run: Callable[..., Any], *given: Any) -> Any:
        """모델 계산 한 단계. 한 번에 하나만 돈다."""
        with self._turn:
            self._turn.wait_for(lambda: not self._busy and (self._mine.hurry or not self._waiting))
            self._busy = True
        try:
            return run(*given)
        finally:
            with self._turn:
                self._busy = False
                self._turn.notify_all()

    def make(self, text: str, hurry: bool) -> tuple[np.ndarray, int]:
        self._mine.hurry = hurry
        with self._turn:
            self._waiting += hurry
        try:
            wave, _ = self._tts.synthesize(
                readable(text), voice_style=self._style, total_steps=5, speed=1.05, lang="ko"
            )
        finally:
            with self._turn:
                self._waiting -= hurry
                self._turn.notify_all()
        return np.asarray(wave).reshape(-1), self._tts.sample_rate


class _Step:
    def __init__(self, real: Any, owner: Supertonic) -> None:
        self._real, self._owner = real, owner

    def __getattr__(self, name: str) -> Any:
        return getattr(self._real, name)

    def run(self, *given: Any) -> Any:
        return self._owner.step(self._real.run, *given)


def trim(wave: np.ndarray, rate: int, last: str) -> np.ndarray:
    """앞뒤의 조용한 곳을 잘라 말 사이가 벌어지지 않게 한다. 문장 가운데서 나눈 앞쪽은 더 바짝 자른다."""
    heard = np.flatnonzero(np.abs(wave) > 0.01)
    if not heard.size:
        return wave
    tail = 0.25 if last in ".!?~…" else 0.12
    return wave[max(0, heard[0] - int(0.04 * rate)) : heard[-1] + int(tail * rate)]


def pack(wave: np.ndarray, rate: int) -> bytes:
    """휴대폰이 내려받기 좋게 줄인다. 그대로면 6초에 500KB가 넘는다."""
    import soundfile

    out = io.BytesIO()
    soundfile.write(out, np.clip(wave, -1, 1), rate, format="MP3")
    return out.getvalue()


class Sounds:
    """서버의 모든 방송이 함께 쓰는 소리 창고. 한 번에 하나씩 만들고, 급한 것은 따로 난 길로 먼저 만든다."""

    def __init__(self, maker: Maker, keep_bytes: int = KEEP_BYTES) -> None:
        self._maker = maker
        self._keep = keep_bytes
        self._have: OrderedDict[str, Sound] = OrderedDict()
        self._size = 0
        self._making: dict[str, asyncio.Task[Sound]] = {}
        self._slow = ThreadPoolExecutor(1, "host-voice")
        self._fast = ThreadPoolExecutor(1, "host-voice-now")

    def key(self, text: str) -> str:
        return hashlib.sha256(f"{self._maker.name}|{text}".encode()).hexdigest()[:32]

    def find(self, text: str) -> Sound | None:
        return self.open(self.key(text))

    def open(self, key: str) -> Sound | None:
        sound = self._have.get(key)
        if sound:
            self._have.move_to_end(key)
        return sound

    async def wait(self, key: str) -> Sound | None:
        """만드는 중이면 다 될 때까지 기다린다. 만든 적이 없으면 None."""
        making = self._making.get(key)
        if making:
            try:
                return await asyncio.shield(making)
            except Exception:  # 까닭은 만들던 쪽이 남긴다
                return None
        return self.open(key)

    async def make(self, text: str, hurry: bool = False) -> Sound:
        """이미 만들었거나 만드는 중이면 그것을 쓴다."""
        key = self.key(text)
        found = self.open(key)
        if found:
            return found
        making = self._making.get(key)
        if making is None:
            making = asyncio.create_task(self._make(key, text, hurry))
            self._making[key] = making
            making.add_done_callback(lambda task: self._done(key, task))
        return await asyncio.shield(making)

    async def _make(self, key: str, text: str, hurry: bool) -> Sound:
        def work() -> Sound:
            wave, rate = self._maker.make(text.replace(FAKE, ""), hurry)
            wave = trim(wave, rate, text.rstrip()[-1:])
            return Sound(key, pack(wave, rate), len(wave) / rate)

        where = self._fast if hurry else self._slow
        return await asyncio.get_running_loop().run_in_executor(where, work)

    def _done(self, key: str, task: asyncio.Task[Sound]) -> None:
        del self._making[key]
        if task.cancelled():
            return
        error = task.exception()
        if error:
            log.warning("솔이의 소리를 만들지 못함: %s", type(error).__name__)
            return
        sound = task.result()
        self._have[key] = sound
        self._size += len(sound.data)
        while self._size > self._keep and len(self._have) > 1:
            _, old = self._have.popitem(last=False)
            self._size -= len(old.data)


class Throat:
    """방송 하나의 목소리. live.Voice의 약속을 따른다."""

    def __init__(self, sounds: Sounds) -> None:
        self._sounds = sounds
        self.soon: list[str] = []  # 곧 할 말
        self._standing: list[str] = []
        self._worker: asyncio.Task | None = None
        self._speaking: asyncio.Task | None = None
        self._bad: set[str] = set()
        self._rushing: dict[str, asyncio.Task] = {}
        self._missed = 0
        self.parts: list[tuple[str, float]] = []  # 지금 말하는 소리들의 이름과 길이(초)

    def made(self, texts: list[str]) -> bool:
        return all(self._sounds.find(text) for text in texts)

    def ready(self, texts: list[str]) -> None:
        self.soon = texts
        self._work()

    def standing(self, texts: list[str]) -> None:
        """품절처럼 언제 할지 모르는 말. 곧 할 말을 다 만든 뒤에 만든다."""
        self._standing = texts
        self._work()

    def rush(self, texts: list[str]) -> None:
        """급한 일이 생겼는데 미리 만들지 못한 말. 만들던 것을 앞질러 만든다."""
        for text in texts:
            if text not in self._bad and text not in self._rushing and not self._sounds.find(text):
                self._rushing[text] = asyncio.get_running_loop().create_task(self._hurry(text))

    async def _hurry(self, text: str) -> None:
        try:
            await self._sounds.make(text, hurry=True)
        except Exception:
            self._bad.add(text)
        finally:
            del self._rushing[text]

    def _work(self) -> None:
        if self._worker is None or self._worker.done():
            self._worker = asyncio.get_running_loop().create_task(self._fill())

    async def _fill(self) -> None:
        while True:
            text = next(
                (
                    t
                    for t in [*self.soon, *self._standing]
                    if t not in self._bad and not self._sounds.find(t)
                ),
                None,
            )
            if text is None:
                return
            try:
                await self._sounds.make(text)
            except Exception:  # 한 문장이 안 돼도 나머지는 만든다
                self._bad.add(text)

    def play(
        self,
        text: str,
        started: Callable[[float], None],
        ended: Callable[[], None],
        failed: Callable[[], None],
        energy: float,
    ) -> None:
        self.stop()
        self._speaking = asyncio.get_running_loop().create_task(
            self._speak(text, started, ended, failed)
        )

    async def _speak(
        self,
        text: str,
        started: Callable[[float], None],
        ended: Callable[[], None],
        failed: Callable[[], None],
    ) -> None:
        loop = asyncio.get_running_loop()
        parts = [text] if self._sounds.find(text) else halves(text)
        guess = len(text) / LETTERS_PER_SECOND
        try:
            first = await self._sounds.make(parts[0], hurry=True)
        except Exception:
            self._missed += 1
            if self._missed >= 2:
                self._missed = 0
                self._speaking = None
                failed()
                return
            # 한 번 못 만들면 그 문장은 자막으로만 넘어간다.
            self.parts = []
            started(guess)
            await asyncio.sleep(guess)
            self._speaking = None
            ended()
            return
        self._missed = 0
        began = loop.time()
        long = first.seconds
        self.parts = [(first.key, first.seconds)]
        if len(parts) > 1:
            rest = first.seconds * len(parts[1]) / max(1, len(parts[0]))
            self.parts.append((self._sounds.key(parts[1]), rest))
            long += rest
            second = loop.create_task(self._sounds.make(parts[1], hurry=True))
            await asyncio.sleep(0)  # 화면이 이름을 받기 전에 만들기 시작해 둔다
            started(long)
            try:
                long = first.seconds + (await second).seconds
            except Exception:
                long = first.seconds
        else:
            started(long)
        await asyncio.sleep(max(0, began + long - loop.time()))
        # 다음 말이 여기서 바로 시작된다. 스스로를 취소하지 않게 먼저 비운다.
        self._speaking = None
        self.parts = []
        ended()

    def stop(self) -> None:
        self.parts = []
        if self._speaking:
            self._speaking.cancel()
            self._speaking = None

    def close(self) -> None:
        self.stop()
        if self._worker:
            self._worker.cancel()


def load() -> Maker | None:
    """HOST_VOICE: supertonic이면 HOST_VOICE_MODEL 폴더의 모델로, fake면 흥얼거리는 소리로 만든다. 비면 소리가 없다."""
    kind = os.environ.get("HOST_VOICE", "")
    if kind == "fake":
        return Hum()
    if kind == "supertonic":
        try:
            return Supertonic(
                os.environ.get("HOST_VOICE_MODEL", ""), os.environ.get("HOST_VOICE_NAME") or "F1"
            )
        except Exception as error:
            log.error("솔이의 목소리를 열지 못함: %s", type(error).__name__)
    return None
