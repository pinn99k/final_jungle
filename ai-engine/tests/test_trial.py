"""시험 방송을 켤 수 있는지. 진짜 AI는 부르지 않는다."""

import json
import os
import tempfile
import time
import unittest
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

from app import scripts
from app.budget import korean_day
from app.host.ollama import purse
from app.main import app

FULL = {
    "SCRIPT_WRITER": "ollama",
    "OLLAMA_API_KEY": "test-secret",
    "AI_HOST_MODEL": "kimi-k3.1-pro",
    "AI_HOST_DAILY_USD": "3",
    "HOST_VOICE": "fake",
}


class TrialTest(unittest.TestCase):
    def setUp(self) -> None:
        purse.cache_clear()
        self.addCleanup(purse.cache_clear)

    def ask(self, **given: str) -> dict:
        purse.cache_clear()
        with patch.dict(os.environ, given), TestClient(app) as client:
            for name in FULL.keys() - given.keys():
                os.environ.pop(name, None)
            while client.get("/host/sounds/none").status_code == 503:
                time.sleep(0.01)
            answer = client.get("/trial")
        self.assertNotIn("test-secret", answer.text, "키의 값은 보내지 않는다")
        return answer.json()

    def test_says_what_is_missing(self) -> None:
        """T-315-33 빠진 설정이 있으면 무엇인지 말한다."""
        ready = self.ask(**FULL)
        self.assertEqual(ready, {"missing": [], "spentUsd": 0, "limitUsd": 3, "fakeVoice": True})
        for name, value, missing in (
            ("SCRIPT_WRITER", "fake", "writer"),
            ("OLLAMA_API_KEY", "", "key"),
            ("AI_HOST_MODEL", "없는 모델", "model"),
            ("AI_HOST_BOT_MODEL", "없는 모델", "model"),
            ("AI_HOST_DAILY_USD", "0", "cap"),
            ("HOST_VOICE", "", "voice"),
        ):
            with self.subTest(name):
                self.assertEqual(self.ask(**FULL | {name: value})["missing"], [missing])
        self.assertEqual(self.ask()["missing"], ["writer", "key", "model", "voice"])

    def test_keeps_enough_for_one_trial(self) -> None:
        """T-315-33 한 번 시험할 돈이 남지 않으면 켜지 못하고, 오늘 쓴 돈을 말한다."""
        with tempfile.TemporaryDirectory() as folder:
            file = Path(folder) / "spent.json"
            for spent, missing in ((2.6, []), (2.7, ["money"]), ("깨짐", ["money"])):
                with self.subTest(spent):
                    file.write_text(json.dumps({"day": korean_day().isoformat(), "usd": spent}))
                    ready = self.ask(**FULL, AI_SPENT_FILE=str(file))
                    self.assertEqual(ready["missing"], missing)
                    self.assertEqual(ready["spentUsd"], spent if spent != "깨짐" else 3)

    def test_gives_up_a_job(self) -> None:
        """T-315-34 그만두라고 한 일만 멈춘다."""
        with TestClient(app) as client:
            self.assertEqual(client.delete("/scripts", params={"job": "trial-1"}).status_code, 204)
        self.assertEqual([*scripts.given_up], ["trial-1"])
        self.addCleanup(scripts.given_up.clear)


if __name__ == "__main__":
    unittest.main()
