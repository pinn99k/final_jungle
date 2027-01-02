import base64
import io
import subprocess
import unittest
import wave
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

from app import local_voice as voice
from app.main import app


def _wav() -> bytes:
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as audio:
        audio.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
        audio.writeframes(b"\x01\x00" * 100)
    return buffer.getvalue()


class LocalVoiceTest(unittest.TestCase):
    def test_korean_text_is_standard_input(self) -> None:
        """T-318-1 한글과 명령처럼 보이는 문자열까지 그대로 읽고 WAV를 반환한다."""
        text = """정면입니다. "$(Write-Output '측면')" <speak>후면</speak>"""
        wav = _wav()
        with (
            TestClient(app) as client,
            patch.object(voice.sys, "platform", "win32"),
            patch.object(voice.subprocess, "run") as run,
        ):
            run.return_value.stdout = wav
            result = client.post("/presenter-voice", json={"text": text})
            self.assertEqual(result.status_code, 200)
            self.assertEqual(base64.b64decode(result.json()["audio"], validate=True), wav)
            args, kwargs = run.call_args
            self.assertEqual(
                args[0][1:], ["-NoProfile", "-NonInteractive", "-File", str(voice._script)]
            )
            self.assertFalse(kwargs.get("shell", False))
            self.assertEqual(kwargs["input"], text.encode("utf-8"))
            self.assertGreater(kwargs["timeout"], 0)

    def test_invalid_lines(self) -> None:
        """T-318-1 빈 대사, 줄바꿈, 제어 문자, 한도 초과는 합성 전에 거절한다."""
        with TestClient(app) as client, patch.object(voice.subprocess, "run") as run:
            for text in ("", "  ", "가\x00나", "가\n나", "가" * (voice.MAX_CHARS + 1), None):
                result = client.post("/presenter-voice", json={"text": text})
                self.assertEqual(result.status_code, 422)
            run.assert_not_called()

    def test_linux_voice(self) -> None:
        """T-318-1 운영 합성기는 명령과 대사를 분리하고 요청 뒤 임시 파일을 지운다."""
        text = "정면입니다. 가격은 10,000원이에요!"
        paths: list[Path] = []

        def render(args: list[str], **options: object) -> None:
            self.assertEqual(args[:-1], ["espeak-ng", "-v", "ko", "-b", "1", "--stdin", "-w"])
            self.assertEqual(options["input"], text.encode("utf-8"))
            self.assertEqual(options["timeout"], 15)
            self.assertFalse(options.get("shell"))
            paths.append(Path(args[-1]))
            paths[-1].write_bytes(_wav())
            if len(paths) == 1:
                raise subprocess.TimeoutExpired(args, 15)

        with (
            TestClient(app) as client,
            patch.object(voice.sys, "platform", "linux"),
            patch.object(voice.subprocess, "run", side_effect=render),
        ):
            self.assertEqual(client.post("/presenter-voice", json={"text": text}).status_code, 503)
            self.assertFalse(paths[0].exists())
            response = client.post("/presenter-voice", json={"text": text})
            self.assertEqual(response.status_code, 200)
            self.assertEqual(base64.b64decode(response.json()["audio"]), _wav())
            self.assertFalse(paths[1].exists())

    def test_unavailable_and_busy(self) -> None:
        """T-318-1 합성기가 없으면 503, 진행 중인 요청이 있으면 추가 실행하지 않는다."""
        with TestClient(app) as client, patch.object(voice.subprocess, "run") as run:
            with patch.object(voice.sys, "platform", "linux"):
                run.side_effect = FileNotFoundError()
                with self.assertRaises(voice.VoiceUnavailable):
                    voice.synthesize("정면")
                result = client.post("/presenter-voice", json={"text": "정면"})
                self.assertEqual(result.status_code, 503)
            run.reset_mock()
            with patch.object(voice.sys, "platform", "win32"), voice._running:
                result = client.post("/presenter-voice", json={"text": "측면"})
                self.assertEqual(result.status_code, 503)
            run.assert_not_called()

    def test_failure_and_retry(self) -> None:
        """T-318-1 시간 초과와 손상된 WAV는 대사를 노출하지 않고 재시도를 허용한다."""
        text = "가" * voice.MAX_CHARS
        wav = _wav()
        with (
            TestClient(app) as client,
            patch.object(voice.sys, "platform", "win32"),
            patch.object(voice.subprocess, "run") as run,
        ):
            run.side_effect = [
                subprocess.TimeoutExpired(text, 15),
                subprocess.CalledProcessError(1, text),
                FileNotFoundError(text),
                subprocess.CompletedProcess([], 0, b"bad"),
                subprocess.CompletedProcess([], 0, wav[:-1]),
                subprocess.CompletedProcess([], 0, bytes(voice.MAX_BYTES + 1)),
                subprocess.CompletedProcess([], 0, wav),
            ]
            with self.assertLogs(voice.log, "WARNING") as logs:
                for _ in range(6):
                    result = client.post("/presenter-voice", json={"text": text})
                    self.assertEqual(result.status_code, 503)
                    self.assertNotIn(text, result.text)
            self.assertNotIn(text, "".join(logs.output))
            self.assertEqual(client.post("/presenter-voice", json={"text": text}).status_code, 200)
