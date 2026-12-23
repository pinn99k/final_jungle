"""음성 연결, 방송 하나의 처리, 검사하지 못한 구간. Redis와 AWS는 가짜이고 음성은 빠르게 넣는다."""

import concurrent.futures
import datetime as dt
import http.server
import json
import logging
import os
import queue
import random
import socket
import tempfile
import threading
import time
import unittest
import urllib.request
from collections.abc import Callable, Iterable
from pathlib import Path
from typing import Any
from unittest import mock

import uvicorn
from redis import ConnectionError as RedisDown
from test_server import wait
from websockets.exceptions import ConnectionClosed
from websockets.sync.client import connect

from app import broadcast, events, hub, main, transcribe
from app.broadcast import AUDIO_LOST, STT_DISCONNECTED, Broadcast, Hello
from app.hub import Hub, Settings
from app.transcribe import DENIED, LOGIN, NETWORK, PIECE, STALLED, MockService

FIRST = dt.datetime(2027, 1, 5, 11, 0, tzinfo=dt.UTC)
PCM = bytes(PIECE)
TICKET = "비밀티켓-1"
Event = dict[str, Any]


class FakeRedis:
    def __init__(self) -> None:
        self.items: list[tuple[str, dict[str, str]]] = []
        self.keys: dict[str, str | bytes] = {}
        self.down = False
        self.lock = threading.Lock()

    def xadd(self, stream: str, item: dict[str, str], maxlen: int, approximate: bool) -> None:
        if self.down:
            raise RedisDown("꺼짐")
        self.items.append((stream, dict(item)))

    def mget(self, keys: list[str]) -> list[bytes | None]:
        if self.down:
            raise RedisDown("꺼짐")
        raws = [self.keys.get(k) for k in keys]
        return [v.encode() if isinstance(v, str) else v for v in raws]

    def getdel(self, key: str) -> bytes | None:
        if self.down:
            raise RedisDown(f"꺼짐 {key}")
        with self.lock:
            value = self.keys.pop(key, None)
        return value.encode() if isinstance(value, str) else value

    def issue(self, ticket: str = TICKET, broadcast: str = "b1", session: str = "s1") -> None:
        value = {"broadcastId": broadcast, "broadcastSessionId": session, "issuedBy": "시험"}
        self.keys[hub.TICKET + ticket] = json.dumps(value)


class Base(unittest.TestCase):
    def setUp(self) -> None:
        logging.disable(logging.CRITICAL)
        self.addCleanup(logging.disable, logging.NOTSET)
        self.redis = FakeRedis()
        folder = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.said: list[tuple[str, Event]] = []  # (세션, 완성된 발언)
        real = Broadcast._said

        def keep(b: Broadcast, line: broadcast.Line) -> None:
            real(b, line)
            said = {"at": line.id, "spokenAt": b._at(line.end), "text": line.text}
            self.said.append((b.session, said))

        patch = mock.patch.object(Broadcast, "_said", keep)
        patch.start()
        self.addCleanup(patch.stop)

    def hub(self, stt: Callable[[str], MockService] | None = None, mock: bool = False) -> Hub:
        settings = Settings(usage_dir=self.folder, mock=mock)
        made = Hub(settings, self.redis, stt or (lambda _: MockService(final_s=2.0)))
        self.addCleanup(made.close)
        return made

    def hello(self, name: str = "1", first: dt.datetime = FIRST) -> Hello:
        ids = {"broadcastId": f"b{name}", "sessionId": f"s{name}"}
        return Hello(token=TICKET, capturedAt=events.utc(first), **ids)

    def open(self, h: Hub, name: str = "1", first: dt.datetime = FIRST) -> Broadcast:
        return h.open(self.hello(name, first))

    def feed(self, b: Broadcast, seqs: Iterable[int]) -> None:
        for seq in seqs:
            b.feed(seq, PCM)

    def finish(self, b: Broadcast) -> None:
        b.end()
        b.thread.join(20)
        self.assertFalse(b.thread.is_alive())
        wait(lambda: self.redis.down or not b.parts.send.__self__.q)

    def results(self, session: str = "s1") -> list[Event]:
        """완성된 발언. at은 발언 번호의 밀리초다."""
        return [said for s, said in list(self.said) if s == session]

    def payloads(self, kind: str, session: str = "s1") -> list[Event]:
        got = [
            json.loads(i["payload"]) for _, i in list(self.redis.items) if i["eventType"] == kind
        ]
        return [e for e in got if e["broadcastSessionId"] == session]

    def gaps(self, session: str = "s1") -> list[tuple[str, str, str]]:
        got = self.payloads("ANALYSIS_GAP", session)
        return [(e["gapStartedAt"], e["gapEndedAt"], e["reason"]) for e in got]


def at(sec: float) -> str:
    return events.utc(FIRST + dt.timedelta(seconds=sec))


def words(text: str, final_s: float = 0.4) -> Callable[[str], MockService]:
    """final_s초마다 한 줄이 완성된다. 기본값이면 단어 하나가 한 줄이다."""
    return lambda _: MockService(final_s=final_s, words=text.split())


class Flow(Base):
    def test_spoken_at_does_not_depend_on_when_the_sound_arrives(self) -> None:
        """말이 끝난 시각은 캡처 시각으로 계산한다. 서버에 늦게 와도 같다."""
        for delay in (0.0, 0.6):
            self.said.clear()
            b = self.open(self.hub(words("촉촉한 아토피 크림", 1.2)))
            self.feed(b, range(6))
            time.sleep(delay)
            self.feed(b, range(6, 12))
            time.sleep(delay)
            self.finish(b)
            want = {"at": 0, "spokenAt": at(1.16), "text": "촉촉한 아토피 크림"}
            self.assertEqual(self.results(), [want])

    def test_three_broadcasts_do_not_mix(self) -> None:
        """한 방송이 멈춰도 나머지는 계속한다."""
        h = self.hub(lambda i: MockService(final_s=0.4, words=[f"{i}-말."]))
        made = [self.open(h, n) for n in "123"]
        with mock.patch.object(made[1].stream, "pump", side_effect=RuntimeError):
            for seq in range(60):
                for b in made:
                    b.feed(seq, PCM)
            for b in (made[0], made[2]):
                self.finish(b)
        for n in "13":
            got = self.results(f"s{n}")
            self.assertEqual((len(got), {e["text"] for e in got}), (15, {f"b{n}-말."}))

    def test_position_is_in_milliseconds(self) -> None:
        for start, last, want in ((4.35, None, 4350), (1.0009, None, 1000), (1.0, 1000, 1001)):
            self.assertEqual(events.position_ms(start, last), want)


class Sound(Base):
    """모의 자막의 단어는 연결을 연 때부터 0.4초마다 하나씩 나온다."""

    def words(self) -> Callable[[str], MockService]:
        return lambda _: MockService(final_s=2.0, words=["아토피"])

    def assert_starts(self, ms: list[int]) -> None:
        self.assertEqual(sorted(e["at"] for e in self.results()), ms)

    def test_missing_sound_does_not_shift_the_time(self) -> None:
        b = self.open(self.hub(self.words()))
        self.feed(b, [*range(20), *range(50, 70)])
        self.finish(b)
        self.assert_starts([0, 5000])
        self.assertEqual(self.gaps(), [(at(2), at(5), AUDIO_LOST)])

    def test_repeated_sound_is_dropped(self) -> None:
        b = self.open(self.hub(self.words()))
        self.feed(b, [*range(20), *range(10), *range(15, 40)])
        self.finish(b)
        self.assert_starts([0, 2000])
        self.assertAlmostEqual(b.stream.sent_s, 4.0)
        self.assertEqual(self.gaps(), [])

    def test_reconnecting_with_the_same_session_continues(self) -> None:
        h = self.hub(self.words())
        b = self.open(h)
        self.feed(b, range(20))
        self.assertIs(self.open(h), b)
        self.feed(b, range(30, 50))
        self.finish(b)
        self.assert_starts([0, 3000])

    def test_another_broadcast_cannot_take_the_session(self) -> None:
        h = self.hub()
        self.open(h)
        with self.assertRaises(hub.Refused):
            self.open(h, first=FIRST + dt.timedelta(seconds=1))

    def test_ending_or_closing_does_not_take_new_sound(self) -> None:
        """마무리하는 방송에 이으면 소리가 사라지므로 거절하고, 끝나면 새로 연다."""
        gate = threading.Event()
        self.addCleanup(gate.set)
        h = self.hub()
        b = self.open(h)
        with mock.patch.object(b.stream, "finish", lambda wait: gate.wait(10)):
            b.end()
            wait(lambda: b.ended)
            with self.assertRaises(hub.Refused):
                self.open(h)
            gate.set()
            b.thread.join(10)
        self.assertIsNot(self.open(h), b)
        h.close()
        with self.assertRaises(hub.Refused):
            self.open(h, "9")

    def test_no_sound_enters_after_the_end_was_asked(self) -> None:
        """end가 아직 처리되지 않았어도 같은 세션으로 잇지 못한다."""
        gate = threading.Event()
        self.addCleanup(gate.set)
        h = self.hub(words("아토피"))
        b = self.open(h)
        with mock.patch.object(b, "_lines", side_effect=lambda: gate.wait(10)):
            self.feed(b, range(8))
            b.end()
            with self.assertRaises(hub.Refused):
                self.open(h)
            self.assertFalse(b.feed(8, PCM))
            self.assertTrue(b.inbox.qsize())  # 앞에 온 소리와 end는 아직 처리되지 않았다
            gate.set()
        b.thread.join(10)
        self.assertEqual(len(self.results()), 2)  # 앞에 온 소리는 모두 검사했다
        self.assertEqual(self.gaps(), [])

    def test_sound_just_before_the_silence_limit_is_kept(self) -> None:
        """5분이 됐다고 보는 순간에 온 소리도 검사한다."""
        with mock.patch.object(broadcast, "KEEP_S", 0.3):
            b = self.open(self.hub(words("아토피")))
            get = b.inbox.get

            def late(timeout: float) -> object:
                try:
                    return get(timeout=timeout)
                except queue.Empty:
                    if b.next is None and time.monotonic() - b.heard > 0.3:
                        self.assertTrue(all(b.feed(seq, PCM) for seq in range(4)))
                    raise

            with mock.patch.object(b, "inbox", mock.Mock(wraps=b.inbox, get=late)):
                wait(self.results)
        self.finish(b)

    def test_quiet_sound_closes_transcribe_and_is_told_once_when_it_returns(self) -> None:
        conns = []

        class Kept(MockService):
            def connect(self, *a: object) -> object:
                conns.append(super().connect(*a))
                return conns[-1]

        with mock.patch.object(broadcast, "QUIET_S", 0.3):
            b = self.open(self.hub(lambda _: Kept(final_s=2.0, words=["아토피"])))
            self.feed(b, range(13))
            wait(lambda: b.mode() == "NOT_ANALYZING")
            wait(lambda: not conns[0].alive)
            wait(self.results)  # 확정되지 않았던 말도 나온다
            self.assertEqual(self.gaps(), [])  # 아직 끝나지 않았다
            self.feed(b, range(43, 63))
            wait(self.gaps)
            self.assertEqual(b.mode(), "RULE_ONLY")
            self.finish(b)
        self.assertEqual(self.gaps(), [(at(1.3), at(4.3), AUDIO_LOST)])
        self.assertEqual([c.alive for c in conns], [False, False])

    def test_sound_that_never_returns_is_closed_at_the_end(self) -> None:
        """다시 오지 않으면 끝난 시각으로 닫는다."""
        with (
            mock.patch.object(broadcast, "QUIET_S", 0.2),
            mock.patch.object(broadcast, "KEEP_S", 1.0),
        ):
            h = self.hub()
            b = self.open(h)
            self.feed(b, range(10))
            wait(lambda: not h.broadcasts)
        wait(self.gaps)
        ((start, end, why),) = self.gaps()
        self.assertEqual((start, why), (at(1), AUDIO_LOST))
        self.assertGreater(end, at(1.9))
        self.assertLess(end, at(4))

    def test_normal_end_has_no_gap(self) -> None:
        b = self.open(self.hub())
        self.feed(b, range(20))
        self.finish(b)
        self.assertEqual(self.gaps(), [])

    def test_restarted_server_does_not_reuse_ids(self) -> None:
        """새 서버는 앞의 상태를 모르고 순번만 이어 받는다(겹침은 tearDown이 본다)."""
        for seqs in (range(33), range(34, 90)):
            h = self.hub(words("아토피", 0.4))
            self.feed(self.open(h), seqs)
            wait(lambda h=h, last=seqs[-1]: h.broadcasts["s1"].next == last + 1)
            wait(lambda h=h: h.broadcasts["s1"].inbox.empty())
            h.close()
        ruled = sorted(e["at"] for e in self.results())
        self.assertEqual((ruled[0], ruled[7:9]), (0, [2800, 3400]))


class Returning(Base):
    """침묵, 다시 잇기, end, 서버 종료가 이어져도 빠진 시간은 빈틈없이 한 번씩 알린다."""

    def setUp(self) -> None:
        super().setUp()
        for name, sec in (("QUIET_S", 0.1), ("KEEP_S", 0.4)):
            patch = mock.patch.object(broadcast, name, sec)
            patch.start()
            self.addCleanup(patch.stop)

    def silence(self, h: Hub, name: str = "1") -> None:
        self.open(h, name).thread.join(10)
        self.assertNotIn(f"s{name}", h.broadcasts)

    def joined(self, session: str = "s1") -> list[str]:
        """맞닿은 구간을 하나로 이은 [시작, 끝]. 빈틈이나 겹침이 있으면 실패한다."""
        gaps = sorted(self.gaps(session))
        self.assertEqual({why for _, _, why in gaps}, {AUDIO_LOST})
        for (_, end, _), (start, _, _) in zip(gaps, gaps[1:], strict=False):
            self.assertEqual(end, start)
        return [gaps[0][0], gaps[-1][1]]

    def test_speech_after_connections_without_sound(self) -> None:
        for name, empty in (("1", 1), ("2", 2)):
            h = self.hub(words("아토피"))
            self.feed(self.open(h, name), range(8))
            wait(lambda h=h: not h.broadcasts)
            for _ in range(empty):
                self.silence(h, name)
            b = self.open(h, name)
            self.feed(b, range(50, 58))
            self.finish(b)
            self.assertEqual(self.joined(f"s{name}"), [at(0.8), at(5)])
            starts = sorted(e["at"] for e in self.results(f"s{name}"))
            self.assertEqual(starts, [0, 400, 5000, 5400])

    def test_end_or_server_stop_without_sound_closes_the_gap(self) -> None:
        for name, empty, stop in (("1", 0, False), ("2", 2, False), ("3", 0, True), ("4", 1, True)):
            h = self.hub(words("아토피"))
            began = time.monotonic()
            self.feed(self.open(h, name), range(8))
            wait(lambda h=h: not h.broadcasts)
            time.sleep(0.3)  # 이어지지 않은 동안도 빠진 시간이다
            for _ in range(empty):
                self.silence(h, name)
            b = self.open(h, name)
            time.sleep(0.05)
            took = time.monotonic() - began
            h.close() if stop else self.finish(b)
            start, end = self.joined(f"s{name}")
            self.assertEqual(start, at(0.8))
            self.assertGreaterEqual(end, at(0.8 + took - 0.1))
            self.assertLess(end, at(0.8 + took + 0.5))

    def test_connection_that_never_speaks_again_is_told_when_it_ends(self) -> None:
        """그 뒤 아무도 다시 잇지 않아도 이어 둔 동안은 알린다."""
        h = self.hub(words("아토피"))
        self.feed(self.open(h), range(8))
        wait(lambda: not h.broadcasts and self.gaps())
        before = self.joined()[1]
        self.silence(h)
        wait(lambda: len(self.gaps()) == 2)
        self.assertGreater(self.joined()[1], before)

    def test_return_after_the_end(self) -> None:
        """end 뒤의 시간은 방송이 아니다. 소리가 다시 오면 그때 알린다."""
        h = self.hub(words("아토피"))
        b = self.open(h)
        self.feed(b, range(8))
        self.finish(b)
        self.finish(self.open(h))
        self.silence(h)
        self.assertEqual(self.gaps(), [])
        b = self.open(h)
        self.feed(b, range(50, 58))
        self.finish(b)
        self.assertEqual(self.gaps(), [(at(0.8), at(5), AUDIO_LOST)])

    def test_sound_from_before_the_told_end_is_not_told_again(self) -> None:
        """시계가 조금 어긋나 앞 구간의 끝보다 이른 소리가 와도 구간은 겹치지 않는다."""
        h = self.hub(words("아토피"))
        self.feed(self.open(h), range(8))
        wait(lambda: not h.broadcasts and self.gaps())
        b = self.open(h)
        self.feed(b, [9, 50])
        self.finish(b)
        self.assertEqual(self.joined(), [at(0.8), at(5)])

    def test_any_order_leaves_no_hole_and_no_overlap(self) -> None:
        # 쉼은 가장 길게 두 번(0.4초) 이어진다. 침묵 한도에 못 미쳐야 쉬는 중에 방송이 끝나지 않는다
        patch = mock.patch.object(broadcast, "KEEP_S", 1.0)
        patch.start()
        self.addCleanup(patch.stop)
        h = self.hub(words("아토피"))

        def go(seed: int) -> tuple[str, list[str], list[tuple[float, float]]]:
            rng, name = random.Random(seed), str(seed)
            did, heard, seq, b = [], [], 0, None
            for step in ["말", *rng.choices(["말", "침묵", "쉼", "end"], k=7), "말"]:
                did.append(step)
                b = b or self.open(h, name)
                if step == "말":
                    n = rng.randint(1, 8)
                    took = [b.feed(i, PCM) for i in range(seq, seq + n)]
                    self.assertTrue(all(took), f"방송이 먼저 끝나 소리를 거절했다: {name} {did}")
                    heard.append((seq / 10, (seq + n) / 10))
                    seq += n + 100  # 실제로 흐른 시간보다 넉넉히 건너뛴다
                    wait(lambda b=b, at=heard[-1][1]: b.next == round(at * 10))
                elif step == "쉼":
                    time.sleep(0.2)
                else:
                    if step == "end":
                        b.end()
                    b.thread.join(10)
                    b = None
            return name, did, heard

        with concurrent.futures.ThreadPoolExecutor(24) as pool:
            done = list(pool.map(go, range(24)))
        h.close()
        for name, did, heard in done:
            told = [(at(a), at(b)) for a, b in heard]
            told += [(a, b) for a, b, _ in self.gaps(f"s{name}")]
            told.sort()
            for (_, end), (start, _) in zip(told, told[1:], strict=False):
                self.assertEqual(end, start, (did, told))


class Failures(Base):
    def test_unexpected_errors_do_not_end_the_broadcast(self) -> None:
        b = self.open(self.hub(words("아토피")))
        with mock.patch.object(b.stream, "skip_to", side_effect=RuntimeError):
            self.feed(b, [0, 5])
            wait(lambda: b.inbox.empty())
            time.sleep(0.05)
        self.feed(b, range(6, 20))
        with mock.patch.object(b.stream, "finish", side_effect=RuntimeError):
            self.finish(b)
        self.assertTrue(self.results())

    def test_transcribe_reconnects_every_time(self) -> None:
        """받아쓰기가 끊길 때마다 한 번씩 알린다."""
        drops = [(1.0, NETWORK), (1.0, NETWORK), (1.0, NETWORK)]
        stt = MockService(final_s=2.0, drops=drops, words=["아토피"])
        b = self.open(self.hub(lambda _: stt))
        self.feed(b, range(50))
        self.finish(b)
        self.assertEqual([why for *_, why in self.gaps()], [STT_DISCONNECTED] * 3)
        self.assertEqual(max(e["spokenAt"] for e in self.results()), at(4.96))
        self.assertEqual(stt.connects, 4)

    def test_transcribe_that_cannot_run_is_told_once_when_it_returns(self) -> None:
        for kind in (LOGIN, DENIED, STALLED):
            self.redis.items.clear()
            self.said.clear()
            stt = MockService(final_s=1.0, fail=[kind, kind], words=["아토피"])
            with (
                mock.patch.object(broadcast, "RETRY_LONG_S", 0.2),
                mock.patch.object(broadcast, "RETRY_S", 0.2),
            ):
                b = self.open(self.hub(lambda _, stt=stt: stt))
                for seqs in (range(10), range(10, 20)):
                    self.feed(b, seqs)
                    wait(lambda b=b: b.inbox.empty() and b.mode() == "NOT_ANALYZING")
                    self.assertEqual(self.gaps(), [])
                    time.sleep(0.3)
                self.feed(b, range(20, 40))
                self.finish(b)
            self.assertEqual(self.gaps(), [(at(0), at(2), STT_DISCONNECTED)])
            self.assertEqual(self.results()[0]["at"], 2000)

    def test_transcribe_that_never_returns_is_closed_at_the_end(self) -> None:
        b = self.open(self.hub(lambda _: MockService(fail=[DENIED])))
        self.feed(b, range(10))
        self.finish(b)
        self.assertEqual(self.gaps(), [(at(0), at(1), STT_DISCONNECTED)])

    def test_gaps_survive_a_server_that_is_turned_off(self) -> None:
        h = self.hub(lambda _: MockService(fail=[DENIED]))
        b = self.open(h)
        self.feed(b, range(10))
        wait(lambda: b.next == 10)
        h.close()
        self.assertEqual(self.gaps(), [(at(0), at(1), STT_DISCONNECTED)])

    def test_two_reasons_do_not_overlap(self) -> None:
        """받아쓰기가 멈춘 채 소리까지 빠졌다."""
        stt = MockService(final_s=1.0, fail=[DENIED], words=["아토피"])
        with mock.patch.object(broadcast, "RETRY_LONG_S", 0.2):
            b = self.open(self.hub(lambda _: stt))
            self.feed(b, range(10))
            wait(lambda: b.next == 10 and b.mode() == "NOT_ANALYZING")
            time.sleep(0.3)
            self.feed(b, range(20, 40))
            self.finish(b)
        want = [(at(0), at(1), STT_DISCONNECTED), (at(1), at(2), AUDIO_LOST)]
        self.assertEqual(self.gaps(), want)

    def test_sound_lost_right_after_transcribe_was_cut(self) -> None:
        """끊긴 것을 처리하기 전에 소리도 빠졌다: 같은 때를 두 번 알리지 않는다."""
        stt = MockService(final_s=0.4, drops=[(1.0, NETWORK)], words=["아토피"])
        b = self.open(self.hub(lambda _: stt))
        self.feed(b, range(10))
        wait(lambda: b.stream.lost)
        self.feed(b, range(20, 30))
        self.finish(b)
        want = [(at(0.76), at(1), STT_DISCONNECTED), (at(1), at(2), AUDIO_LOST)]
        self.assertEqual(self.gaps(), want)

    def test_daily_money_limit_is_shared_and_survives(self) -> None:
        """앞 서버가 쓴 금액이 파일로 이어진다."""
        with mock.patch.object(hub, "DAILY_LIMIT_USD", 0.001):  # 약 6초
            b = self.open(self.hub())
            self.feed(b, range(40))
            self.finish(b)
            spent = self.hub().usage.today_s()
            self.assertAlmostEqual(spent, 4.0)
            logging.disable(logging.NOTSET)
            with self.assertLogs("app.broadcast", "WARNING") as logs:
                b = self.open(self.hub(), "2")
                self.feed(b, range(40))
                self.finish(b)
        self.assertIn("하루 한도 도달", "".join(logs.output))
        ((_, end, why),) = self.gaps("s2")
        self.assertEqual((end, why), (at(4), STT_DISCONNECTED))
        self.assertGreater(b.stream.sent_s, 1.8)
        self.assertLessEqual(self.hub().usage.today_s(), 6.0)

    def test_connections_that_never_answer_are_one_gap_and_wait(self) -> None:
        """연결은 되지만 결과 없이 끊기는 일이 이어진다."""
        stt = MockService(word_s=0.4, drops=[(0.1, NETWORK)] * 1000)
        b = self.open(self.hub(lambda _: stt))
        for seq in range(25):  # 2.5초 동안 실제 속도로
            b.feed(seq, PCM)
            time.sleep(0.1)
        self.assertLess(stt.connects, 6)
        self.assertEqual((self.gaps(), b.mode()), ([], "NOT_ANALYZING"))
        self.finish(b)
        self.assertEqual(self.gaps(), [(at(0), at(2.5), STT_DISCONNECTED)])

    def test_one_gap_when_transcribe_answers_again(self) -> None:
        """방송이 끝나기 전이라도 받아쓰기가 돌아오면 바로 알린다."""
        stt = MockService(final_s=0.4, drops=[(0.1, NETWORK)] * 3, words=["아토피"])
        with mock.patch.object(broadcast, "RETRY_S", 0.05):
            b = self.open(self.hub(lambda _: stt))
            for seq in range(40):
                b.feed(seq, PCM)
                time.sleep(0.02)
            wait(self.gaps)
            self.assertEqual(b.mode(), "RULE_ONLY")
            self.finish(b)
        ((start, end, why),) = self.gaps()
        self.assertEqual((start, why, stt.connects), (at(0), STT_DISCONNECTED, 4))
        self.assertEqual(at(min(e["at"] for e in self.results()) / 1000), end)

    def test_cut_after_the_end_signal_is_a_gap(self) -> None:
        """소리가 멈췄을 때, 순번을 건너뛸 때, 방송이 끝날 때. 확정된 말 뒤부터가 빠졌다."""
        for why in (NETWORK, DENIED, LOGIN, STALLED):
            for case in ("쉼", "건너뜀", "끝"):
                self.redis.items.clear()
                self.said.clear()
                stt = MockService(final_s=1.0, stable_s=9, cuts=[why], words=["아토피"])
                with mock.patch.object(broadcast, "QUIET_S", 0.15):
                    b = self.open(self.hub(lambda _, stt=stt: stt))
                    self.feed(b, range(18))
                    if case == "쉼":
                        wait(lambda b=b: b.mode() == "NOT_ANALYZING")
                    if case != "끝":
                        self.feed(b, range(30, 50))
                    self.finish(b)
                want = [(at(1.56), at(1.8), STT_DISCONNECTED)]
                if case != "끝":
                    want.append((at(1.8), at(3), AUDIO_LOST))
                self.assertEqual(sorted(self.gaps()), want, (why, case))


class Server(Base):
    GOOD = {"broadcastId": "b1", "sessionId": "s1", "capturedAt": at(0), "token": TICKET}

    def serve(self, h: Hub | None) -> str:
        main.app.state.hub = h
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]
        server = uvicorn.Server(uvicorn.Config(main.app, port=port, log_level="critical"))
        thread = threading.Thread(target=server.run, daemon=True)
        thread.start()

        def stop() -> None:
            server.should_exit = True
            thread.join(10)

        self.addCleanup(stop)
        wait(lambda: server.started)
        return f"127.0.0.1:{port}"

    def refused(self, address: str, first: str | bytes) -> None:
        with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
            ws.send(first)
            with self.assertRaises(ConnectionClosed) as closed:
                ws.recv(timeout=5)
        self.assertEqual(closed.exception.rcvd.code, 1008)

    def health(self, address: str) -> Event:
        for path in ("health", "stt-health"):
            with urllib.request.urlopen(f"http://{address}/{path}", timeout=5) as r:
                self.assertEqual(r.status, 200)
                got = json.load(r)
        return got

    def test_whole_way_and_health(self) -> None:
        address = self.serve(self.hub(hub.mock_stt, mock=True))
        self.redis.issue()
        with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
            ws.send(json.dumps(self.GOOD | {"새 필드": 1}))
            for seq in (*range(60), *range(70, 90)):
                ws.send(seq.to_bytes(4, "big") + PCM)
            wait(lambda: self.results() and self.gaps())
            got = self.health(address)
            self.assertEqual((got["mode"], got["analysis"]), ("mock", "RULE_ONLY"))
            ws.send('{"type": "end"}')
            with self.assertRaises(ConnectionClosed):
                ws.recv(timeout=5)
        self.assertEqual({s for s, _ in self.redis.items}, {"stream:analysis:results:mock"})

    def test_connections_without_a_good_ticket_are_refused(self) -> None:
        stt = mock.Mock(side_effect=AssertionError)
        h = self.hub(stt)
        address = self.serve(h)
        logging.disable(logging.NOTSET)
        with self.assertLogs("app", "INFO") as logs:
            for change in ({"token": ""}, {"token": "비밀" * 200}, {"capturedAt": "어제"}, {}):
                self.refused(address, json.dumps(self.GOOD | change))  # {}: 없거나 만료된 티켓
            self.refused(address, "비밀값")
            self.refused(address, b"\0")
            for other in ({"broadcast": "b2"}, {"session": "s2"}):
                self.redis.issue(**other)
                self.refused(address, json.dumps(self.GOOD))
                self.assertEqual(self.redis.keys, {})  # 거절해도 티켓은 쓴 것이다
            for value in ("{", b"\xac\xed", '{"broadcastId": "b1"}', "null"):
                self.redis.keys[hub.TICKET + TICKET] = value
                self.refused(address, json.dumps(self.GOOD))
            self.redis.issue()
            self.redis.down = True
            self.refused(address, json.dumps(self.GOOD))
        self.assertNotIn("비밀", "".join(logs.output))
        self.assertIn("Redis에서 티켓을 읽지 못했다(ConnectionError)", "".join(logs.output))
        self.assertEqual((h.broadcasts, self.redis.items), ({}, []))
        stt.assert_not_called()

    def test_ticket_works_once_and_reconnecting_needs_a_new_one(self) -> None:
        h = self.hub()
        address = self.serve(h)
        self.redis.issue()
        with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
            ws.send(json.dumps(self.GOOD))
            ws.send((0).to_bytes(4, "big") + PCM)
            wait(lambda: h.broadcasts and h.broadcasts["s1"].next == 1)
        first = h.broadcasts["s1"]
        self.refused(address, json.dumps(self.GOOD))
        self.redis.issue("새 티켓")
        with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
            ws.send(json.dumps(self.GOOD | {"token": "새 티켓"}))
            ws.send((10).to_bytes(4, "big") + PCM)
            wait(lambda: first.next == 11)
        self.assertIs(h.broadcasts["s1"], first)

    def test_long_silence_closes_the_socket_and_the_same_session_can_return(self) -> None:
        """끝난 방송으로 소리가 계속 들어가지 않는다. 다시 이으면 그 사이도 알린다."""
        h = self.hub(words("아토피"))
        address = self.serve(h)
        self.redis.issue()
        with (
            mock.patch.object(broadcast, "QUIET_S", 0.2),
            mock.patch.object(broadcast, "KEEP_S", 0.6),
        ):
            with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
                ws.send(json.dumps(self.GOOD))
                for seq in range(8):
                    ws.send(seq.to_bytes(4, "big") + PCM)
                with self.assertRaises(ConnectionClosed) as closed:
                    ws.recv(timeout=5)
            self.assertEqual(closed.exception.rcvd.code, 1001)
            wait(lambda: not h.broadcasts)
            self.redis.issue("새 티켓")
            with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
                ws.send(json.dumps(self.GOOD | {"token": "새 티켓"}))
                for seq in range(50, 58):
                    ws.send(seq.to_bytes(4, "big") + PCM)
                ws.send('{"type": "end"}')
                with self.assertRaises(ConnectionClosed):
                    ws.recv(timeout=5)
        wait(lambda: not h.broadcasts and len(self.results()) == 4 and len(self.gaps()) == 2)
        (a, b, why), (c, d, why2) = sorted(self.gaps())
        self.assertEqual((a, b, d), (at(0.8), c, at(5)))
        self.assertEqual({why, why2}, {AUDIO_LOST})
        self.assertEqual(sorted(e["at"] for e in self.results()), [0, 400, 5000, 5400])

    def test_same_ticket_at_the_same_time_lets_one_in(self) -> None:
        h = self.hub()
        address = self.serve(h)
        self.redis.issue()
        ready = threading.Barrier(8)

        def go(_: int) -> bool:
            with connect(f"ws://{address}/stt-ws", proxy=None) as ws:
                ready.wait(5)
                ws.send(json.dumps(self.GOOD))
                try:
                    ws.recv(timeout=1.5)
                except TimeoutError:
                    return True  # 열려 있다
                except ConnectionClosed:
                    return False

        with concurrent.futures.ThreadPoolExecutor(8) as pool:
            self.assertEqual(sum(pool.map(go, range(8))), 1)


class Secrets(Base):
    def test_nothing_secret_in_logs_or_health(self) -> None:
        settings = Settings(usage_dir=self.folder, redis_password="비밀번호", redis_port=1)
        self.assertNotIn("비밀번호", repr(settings))
        self.assertNotIn(TICKET, repr(self.hello()))
        logging.disable(logging.NOTSET)
        drops = [(1.0, NETWORK), (0.5, LOGIN)]
        stt = MockService(final_s=0.4, drops=drops, words=["비밀자막", "아토피"])
        with self.assertLogs("app", "DEBUG") as logs:
            h = Hub(settings, None, lambda _: stt)
            self.addCleanup(h.close)
            with self.assertRaises(hub.Refused):  # 실제 연결을 해 보고 실패한다
                h.admit(self.hello())
            b = self.open(h)
            self.feed(b, [*range(30), *range(40, 60)])
            b.end()
            b.thread.join(15)
            health = json.dumps(h.health(), ensure_ascii=False)
        text = "".join(logs.output) + health
        self.assertIn("Transcribe가 멈췄다: 's1' 로그인 만료", text)
        self.assertNotRegex(text, "비밀|아토피")


class Metadata(http.server.BaseHTTPRequestHandler):
    """가짜 EC2 메타데이터(IMDSv2)."""

    def do_PUT(self) -> None:
        ok = (
            self.path == "/latest/api/token"
            and self.headers["X-aws-ec2-metadata-token-ttl-seconds"]
        )
        self.answer(200 if ok else 400, "SECRETTOKEN")

    def do_GET(self) -> None:
        s = self.server
        s.asked += 1
        if self.headers["X-aws-ec2-metadata-token"] != "SECRETTOKEN":
            return self.answer(401, "")
        if s.status != 200:
            return self.answer(s.status, "비밀 오류")
        if self.path == transcribe.ROLE_PATH:
            return self.answer(200, "secret-role\n")
        if self.path != transcribe.ROLE_PATH + "secret-role":
            return self.answer(404, "")
        s.made += 1
        until = dt.datetime.now(dt.UTC) + dt.timedelta(seconds=s.life)
        keys = {
            "AccessKeyId": f"SECRETKEY{s.made}",
            "SecretAccessKey": "비밀키",
            "Token": "비밀세션",
        }
        keys["Expiration"] = until.strftime("%Y-%m-%dT%H:%M:%SZ")
        self.answer(200, json.dumps({"Code": "Success"} | keys) if s.body is None else s.body)

    def answer(self, status: int, text: str) -> None:
        body = text.encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *a: object) -> None: ...


class ServerRole(Base):
    """EC2 서버에 붙은 권한. 가짜 메타데이터 서버로만 본다."""

    def setUp(self) -> None:
        super().setUp()
        self.meta = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Metadata)
        self.meta.status, self.meta.life, self.meta.body = 200, 3600, None
        self.meta.asked = self.meta.made = 0
        threading.Thread(target=self.meta.serve_forever, daemon=True).start()
        self.addCleanup(self.meta.server_close)
        self.addCleanup(self.meta.shutdown)
        for patch in (
            mock.patch.object(transcribe, "METADATA", f"127.0.0.1:{self.meta.server_port}"),
            mock.patch.dict(os.environ, {"AWS_ACCESS_KEY_ID": "", "AWS_SECRET_ACCESS_KEY": ""}),
        ):
            patch.start()
            self.addCleanup(patch.stop)
        self.aws = transcribe.Service("", transcribe.env_credentials)

    def test_keys_are_reused_and_renewed_before_they_expire(self) -> None:
        got = [self.aws.login()["AccessKeyId"] for _ in range(3)]
        self.assertEqual(got, ["SECRETKEY1"] * 3)
        self.assertEqual(self.aws.login()["SessionToken"], "비밀세션")
        self.aws.creds = None
        self.meta.life = 100  # 2분도 남지 않았다
        got = [self.aws.login()["AccessKeyId"] for _ in range(2)]
        self.assertEqual(got, ["SECRETKEY2", "SECRETKEY3"])

    def test_keys_that_still_work_are_used_when_renewing_fails(self) -> None:
        self.meta.life = 100
        self.aws.login()
        self.meta.status = 500
        self.assertEqual(self.aws.login()["AccessKeyId"], "SECRETKEY1")
        self.aws.creds["Expiration"] = "2026-01-01T00:00:00Z"
        with self.assertRaises(transcribe.AwsError):
            self.aws.login()

    def test_no_permission_is_logged_and_the_server_stays_up(self) -> None:
        logging.disable(logging.NOTSET)
        for status, body in (
            (404, None),
            (200, "비밀 깨짐"),
            (200, '{"Code": "Failed"}'),
            (200, "[]"),
        ):
            self.meta.status, self.meta.body = status, body
            self.redis.items.clear()
            self.said.clear()
            with self.assertLogs("app", "WARNING") as logs:
                h = self.hub(lambda _: self.aws)
                b = self.open(h)
                self.feed(b, range(5))
                wait(lambda b=b: b.mode() == "NOT_ANALYZING")
                self.assertEqual(h.health()["analysis"], "NOT_ANALYZING")
                self.finish(b)
            text = "".join(logs.output)
            self.assertIn("EC2 서버에 붙은 AWS 권한을 받지 못했다", text)
            self.assertNotRegex(text, "비밀|SECRET|secret")
            self.assertEqual(self.gaps(), [(at(0), at(0.5), STT_DISCONNECTED)])

    def test_unreachable_metadata_fails_in_time(self) -> None:
        with socket.socket() as s:  # 받기만 하고 답하지 않는다
            s.bind(("127.0.0.1", 0))
            s.listen()
            start = time.monotonic()
            with mock.patch.object(transcribe, "METADATA", f"127.0.0.1:{s.getsockname()[1]}"):
                with self.assertRaises(transcribe.AwsError) as e:
                    self.aws.login()
        self.assertEqual(e.exception.kind, LOGIN)
        self.assertLess(time.monotonic() - start, transcribe.CONNECT_S)


if __name__ == "__main__":
    unittest.main()
