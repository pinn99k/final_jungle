"""서버가 켜지는지, Redis가 멈춰도 결과를 순서대로 보내는지 본다. 실제 Redis는 쓰지 않는다."""

import json
import os
import re
import socket
import tempfile
import threading
import time
import unittest
import urllib.request
from collections.abc import Callable
from unittest import mock

import uvicorn
from redis import ConnectionError as RedisDown
from redis import SSLConnection
from websockets.exceptions import ConnectionClosed
from websockets.sync.client import connect

from app import events, main, outbox
from app.hub import Hub, Settings

IDLE = {
    "mode": "real",
    "analysis": "IDLE",
    "broadcasts": {"RULE_ONLY": 0, "NOT_ANALYZING": 0},
    "redis": "OK",
    "queued": 0,
    "dropped": 0,
}
DOWN = IDLE | {"redis": "UNAVAILABLE"}


def wait(check: Callable[[], object], sec: float = 8.0) -> None:
    end = time.monotonic() + sec
    while not check():
        if time.monotonic() > end:
            raise AssertionError("기다리던 일이 일어나지 않았다")
        time.sleep(0.01)


class FakeRedis:
    def __init__(self) -> None:
        self.items: list[tuple[str, dict[str, str]]] = []
        self.error: Exception | None = None
        self.maxlen: tuple[int, bool] | None = None

    def xadd(self, stream: str, item: dict[str, str], maxlen: int, approximate: bool) -> None:
        if self.error:
            raise self.error
        self.maxlen = maxlen, approximate
        self.items.append((stream, dict(item)))


def gaps(count: int) -> list[events.Event]:
    text = (events.SCHEMAS / "examples/analysis-gap-audio-lost.json").read_text("utf-8")
    return [events.Event(events.event_id(str(n)), "ANALYSIS_GAP", "42", text) for n in range(count)]


class Sending(unittest.TestCase):
    def setUp(self) -> None:
        self.redis = FakeRedis()
        patch = mock.patch.object(outbox, "RETRY_S", 0.05)
        patch.start()
        self.addCleanup(patch.stop)
        self.hub = Hub(Settings(), self.redis)
        self.addCleanup(self.hub.close)

    def ids(self) -> list[str]:
        return [item["eventId"] for _, item in self.redis.items]

    def test_sends_to_the_contract_stream(self) -> None:
        self.hub.outbox.put(gaps(1)[0])
        wait(lambda: self.redis.items)
        stream, item = self.redis.items[0]
        self.assertEqual((stream, self.redis.maxlen), ("stream:analysis:results", (10_000, True)))
        self.assertEqual(
            list(item), ["eventId", "eventType", "broadcastId", "timestamp", "payload"]
        )
        self.assertTrue(all(isinstance(v, str) for v in item.values()))

    def test_waits_for_redis_and_keeps_the_order(self) -> None:
        for error in (RedisDown("꺼짐"), RuntimeError("뜻밖의 오류")):
            self.redis.items.clear()
            self.redis.error, sent = error, gaps(25)
            with self.assertLogs("app.outbox", "INFO") as logs:
                for e in sent:
                    self.hub.outbox.put(e)
                wait(lambda: not self.hub.outbox.ok)
                self.assertEqual(self.hub.health(), DOWN | {"queued": 25})
                self.redis.error = None
                wait(lambda: self.hub.outbox.ok and not self.hub.outbox.q)
            self.assertEqual(self.ids(), [e.id for e in sent])
            self.assertNotIn(str(error), "".join(logs.output))  # 오류 글은 적지 않는다

    def test_overflow_drops_the_oldest(self) -> None:
        self.redis.error, sent = RedisDown("꺼짐"), gaps(1007)
        with self.assertLogs("app.outbox", "WARNING") as logs:
            for e in sent:
                self.hub.outbox.put(e)
            wait(lambda: "모두 7개" in "".join(logs.output))
            self.assertEqual(self.hub.health(), DOWN | {"queued": 1000, "dropped": 7})
            self.redis.error = None
            wait(lambda: not self.hub.outbox.q)
        self.assertEqual(self.ids(), [e.id for e in sent[7:]])

    def test_a_broken_event_does_not_hold_back_the_others(self) -> None:
        """형식이 틀린 이벤트만 버리고, Redis가 멈춰 모아 둔 것은 순서대로 보낸다."""
        a, b, c = gaps(3)
        broken = [
            events.Event(events.event_id("x"), "ANALYSIS_GAP", "", "비밀 자막"),
            events.Event("틀린 ID", "틀린 종류", "42\n가짜 줄", "비밀 자막\ud800"),
        ]
        self.redis.error = RedisDown("꺼짐")
        with self.assertLogs("app.outbox", "WARNING") as logs:
            for e in (broken[0], a, broken[1], b, broken[0]):
                self.hub.outbox.put(e)
            wait(lambda: not self.hub.outbox.ok)
            self.assertEqual(self.hub.health(), DOWN | {"queued": 4, "dropped": 1})
            self.redis.error = None
            self.hub.outbox.put(c)
            wait(lambda: not self.hub.outbox.q)
        self.assertEqual(self.ids(), [a.id, b.id, c.id])
        self.assertEqual(self.hub.health(), IDLE | {"dropped": 3})
        text = "".join(logs.output)
        self.assertEqual(text.count("보낼 수 없는 이벤트를 버렸다"), 3)
        self.assertIn("'42\\n가짜 줄' 틀린 종류", text)  # 방송 ID의 줄바꿈이 로그를 나누지 않는다
        self.assertIn("broadcastId", text)  # 무엇이 틀렸는지 알 수 있다
        self.assertNotIn("비밀", text)
        self.assertNotIn("넘어", text)  # 넘쳐서 버린 것으로 세지 않는다

    def test_closing_sends_what_is_left(self) -> None:
        sent = gaps(50)
        for e in sent:
            self.hub.outbox.put(e)
        self.hub.close()
        self.assertEqual(self.ids(), [e.id for e in sent])


class Server(unittest.TestCase):
    def test_empty_settings_still_serve_health_and_refuse_sound(self) -> None:
        """설정이 비어 있고 Redis가 없어도 켜지고, 비밀번호는 헬스에 나오지 않는다."""
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        env = {
            k: v for k, v in os.environ.items() if not re.match("REDIS_|AWS_|LLM_|STT_|ENGINE_", k)
        }
        # 이 PC에서 켜 둔 Redis에 붙지 않게 없는 포트를 준다
        env |= {"REDIS_HOST": "", "REDIS_PORT": "1", "REDIS_PASSWORD": "비밀값"}
        env["USAGE_DIR"] = folder.name
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]
        server = uvicorn.Server(uvicorn.Config(main.app, port=port, log_level="critical"))
        thread = threading.Thread(target=server.run, daemon=True)
        with mock.patch.dict(os.environ, env, clear=True):
            thread.start()
            wait(lambda: server.started)
            for path in ("health", "stt-health"):
                with urllib.request.urlopen(f"http://127.0.0.1:{port}/{path}", timeout=5) as r:
                    self.assertEqual(r.status, 200)
                    self.assertEqual(json.load(r), {"status": "ok", "service": "ai-engine"} | IDLE)
            hello = {"broadcastId": "1", "sessionId": "s", "token": "t"}
            hello["capturedAt"] = "2027-01-05T11:00:00.000Z"
            with connect(f"ws://127.0.0.1:{port}/stt-ws", proxy=None) as ws:
                ws.send(json.dumps(hello))
                with self.assertRaises(ConnectionClosed) as closed:
                    ws.recv(timeout=5)
            self.assertEqual(closed.exception.rcvd.code, 1008)
            server.should_exit = True
            thread.join(10)
        self.assertFalse(thread.is_alive())


class Setup(unittest.TestCase):
    def test_port(self) -> None:
        for value, want in (("", 8000), ("8001", 8001)):
            with (
                mock.patch.dict(os.environ, {"AI_ENGINE_PORT": value}),
                mock.patch.object(uvicorn, "run") as run,
            ):
                main.run()
            self.assertEqual(run.call_args.kwargs["port"], want)

    def test_settings_come_from_the_environment(self) -> None:
        env = {
            "ENGINE_MODE": "",
            "AWS_PROFILE": "",
            "USAGE_DIR": "",
            "REDIS_HOST": "redis",
            "REDIS_PORT": "6380",
            "REDIS_PASSWORD": "p",
            "REDIS_SSL_ENABLED": "True",
        }
        with mock.patch.dict(os.environ, env):
            got = Settings.from_env()
        want = Settings(redis_host="redis", redis_port=6380, redis_password="p", redis_ssl=True)
        self.assertEqual(got, want)
        self.assertNotIn("'p'", repr(got))
        with mock.patch.dict(os.environ, dict.fromkeys(env, "")):
            self.assertEqual(Settings.from_env(), Settings())
        for name, value in (("ENGINE_MODE", "Mock"), ("REDIS_SSL_ENABLED", "yes")):
            with mock.patch.dict(os.environ, {name: value}):
                self.assertRaises(ValueError, Settings.from_env)
        with mock.patch.dict(os.environ, {"ENGINE_MODE": "mock"}):
            self.assertTrue(Settings.from_env().mock)

    def test_redis_uses_the_password_and_checks_the_certificate(self) -> None:
        plain, secure = outbox.connect("h", 1), outbox.connect("h", 1, "p", True)
        self.assertIsNone(plain.connection_pool.make_connection().password)
        made = secure.connection_pool.make_connection()
        self.assertIsInstance(made, SSLConnection)
        self.assertEqual((made.password, made.check_hostname), ("p", True))
        self.assertEqual(made.cert_reqs.name, "CERT_REQUIRED")


if __name__ == "__main__":
    unittest.main()
