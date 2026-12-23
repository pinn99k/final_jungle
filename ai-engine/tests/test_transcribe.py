"""Transcribe 연결, 줄 나누기, 금액 한도. 모의 연결만 쓰고 AWS를 부르지 않는다."""

import datetime as dt
import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from typing import Any
from unittest import mock

from app import transcribe as tr
from app.usage import LIMIT, Usage

RATE = 0.0001667


def item(start: float, text: str, stable: bool = True) -> dict[str, Any]:
    kind = "punctuation" if text in tr.ENDERS else "pronunciation"
    return {
        "StartTime": start,
        "EndTime": start + 0.3,
        "Content": text,
        "Type": kind,
        "Stable": stable,
    }


def result(items: list[dict[str, Any]], final: bool) -> dict[str, Any]:
    return {"ResultId": "a", "IsPartial": not final, "Alternatives": [{"Items": items}]}


class LinesTest(unittest.TestCase):
    def test_sentence_end_completes_and_words_never_change(self) -> None:
        lines = tr.Lines()
        lines.update(result([item(0, "가"), item(0.4, "나."), item(0.8, "다", False)], False), 10.0)
        self.assertEqual(lines.take(), [(10.0, 10.7, "가 나.")])
        self.assertEqual(lines.pending_spans(), [(10.8, 11.1)])
        lines.update(result([item(0, "카"), item(0.4, "나."), item(0.8, "라")], True), 10.0)
        self.assertEqual(lines.take(), [(10.8, 11.1, "라")])
        self.assertEqual(len(lines.revised), 1)

    def test_three_seconds_completes_stable_words_only(self) -> None:
        lines = tr.Lines()
        lines.update(result([item(0, "가"), item(0.4, "나", False)], False), 0.0)
        lines.tick(2.9)
        self.assertEqual(lines.take(), [])
        lines.tick(3.0)
        self.assertEqual([text for _, _, text in lines.take()], ["가"])

    def test_late_period_does_not_make_a_line(self) -> None:
        lines = tr.Lines()
        lines.update(result([item(0, "가")], False), 0.0)
        lines.tick(3.0)
        lines.take()
        lines.update(result([item(0, "가"), item(0.3, "."), item(0.9, "나")], True), 0.0)
        self.assertEqual([text for _, _, text in lines.take()], ["나"])
        self.assertEqual((lines.take_stops(), lines.take_stops()), ([0.3], []))


class EngineTest(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.ledger = Path(folder.name) / "usage.json"

    def play(self, service: tr.MockService, seconds: float, limit: float = 1.0) -> tr.Engine:
        engine = tr.Engine(service, Usage(self.ledger, RATE, limit))
        for i in range(round(seconds * 10)):
            engine.append(b"\0" * tr.PIECE)
            engine.pump((i + 1) / 10)
        engine.finish()
        return engine

    def test_no_word_is_lost_or_repeated(self) -> None:
        lines = self.play(tr.MockService(), 20).lines.take()
        words = [word for _, _, text in lines for word in text.split()]
        self.assertEqual(words, [f"모의{i}" for i in range(1, 51)])
        self.assertTrue(all(end - start <= tr.LINE_S for start, end, _ in lines[:-1]))

    def test_drop_reconnects_once_and_resends_the_rest(self) -> None:
        service = tr.MockService(drops=[(1.2, tr.NETWORK)])
        engine = self.play(service, 4)
        self.assertEqual((service.connects, engine.reconnects, engine.error), (2, 1, ""))
        self.assertAlmostEqual(service.sent, 4.0)

    def test_second_drop_stops_and_leaves_a_gap(self) -> None:
        service = tr.MockService(drops=[(1.0, tr.NETWORK), (1.0, tr.NETWORK)])
        engine = self.play(service, 4)
        self.assertEqual((service.connects, engine.error), (2, tr.NETWORK))
        self.assertAlmostEqual(engine.gaps[-1][1], 4.0)

    def test_login_and_permission_errors_do_not_reconnect(self) -> None:
        for kind in (tr.LOGIN, tr.DENIED):
            service = tr.MockService(fail=[kind])
            engine = self.play(service, 1)
            self.assertEqual((service.connects, engine.error), (1, kind))
            self.assertEqual([[round(s, 1), round(e, 1)] for s, e in engine.gaps], [[0.0, 1.0]])

    def test_daily_limit_stops_sending_and_survives_restart(self) -> None:
        engine = self.play(tr.MockService(), 4, limit=RATE * 2)
        self.assertEqual((engine.error, round(engine.sent_s, 1)), (LIMIT, 2.0))
        service = tr.MockService()
        again = self.play(service, 1, limit=RATE * 2)
        self.assertEqual((again.error, service.sent), (LIMIT, 0.0))


class ProtocolTest(unittest.TestCase):
    def test_event_round_trip_and_checksum(self) -> None:
        message = tr.encode_event(b"\1\2\3")
        self.assertEqual(tr.decode_event(message), (tr.AUDIO, b"\1\2\3"))
        with self.assertRaises(ValueError):
            tr.decode_event(message[:-1] + bytes([message[-1] ^ 1]))

    def test_presigned_url_has_settings_and_no_secret(self) -> None:
        creds = {"AccessKeyId": "ID", "SecretAccessKey": "NOT-A-KEY", "SessionToken": "tok/en+="}
        now = dt.datetime(2026, 12, 22, 1, 2, 3, tzinfo=dt.timezone.utc)
        host, path = tr.presign(creds, now)
        self.assertEqual(host, "transcribestreaming.ap-northeast-2.amazonaws.com:8443")
        for part in ("language-code=ko-KR", "sample-rate=16000", "X-Amz-Date=20261222T010203Z"):
            self.assertIn(part, path)
        self.assertIn("X-Amz-Security-Token=tok%2Fen%2B%3D", path)
        self.assertNotIn("NOT-A-KEY", path)

    def test_login_errors_keep_only_the_kind(self) -> None:
        def cli(code: int, out: str = "", err: str = "") -> Any:
            return lambda *a, **k: subprocess.CompletedProcess(a, code, out, err)

        for err, kind in (
            ("Token has expired and refresh failed", tr.LOGIN),
            ("Could not connect to the endpoint URL", tr.NETWORK),
        ):
            with self.assertRaises(tr.AwsError) as caught:
                tr.credentials("p", cli(255, err=err))
            self.assertEqual((caught.exception.kind, str(caught.exception)), (kind, kind))
        keys = {"AccessKeyId": "a", "SecretAccessKey": "b", "SessionToken": "c", "Expiration": "x"}
        self.assertEqual(tr.credentials("p", cli(0, json.dumps(keys))), keys)

    def test_aws_keys_from_the_environment_come_first(self) -> None:
        env = {"AWS_ACCESS_KEY_ID": "a", "AWS_SECRET_ACCESS_KEY": "b", "AWS_SESSION_TOKEN": "c"}
        with mock.patch.dict(os.environ, env):
            got = tr.env_credentials("p")
            self.assertEqual((got["AccessKeyId"], got["SessionToken"]), ("a", "c"))
        empty = dict.fromkeys(env, "")
        with (
            mock.patch.dict(os.environ, empty),
            mock.patch.object(tr, "credentials", return_value={"x": "cli"}) as cli,
            mock.patch.object(tr, "instance_credentials", return_value={"x": "ec2"}),
        ):
            self.assertEqual(tr.env_credentials("p"), {"x": "cli"})
            cli.assert_called_once_with("p")
            self.assertEqual(tr.env_credentials(""), {"x": "ec2"})


if __name__ == "__main__":
    unittest.main()
