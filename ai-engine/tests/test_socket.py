"""Transcribe와의 TLS WebSocket. 상대는 이 PC 안의 시험 서버이고 AWS를 부르지 않는다."""

import contextlib
import json
import os
import select
import socket
import ssl
import threading
import time
import unittest
from unittest import mock

from app import transcribe as tr


def local_tls(server: bool) -> ssl.SSLContext:
    """시험용 TLS. 상대를 확인하지 않는 익명 암호라 인증서와 키 파일이 필요 없다."""
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER if server else ssl.PROTOCOL_TLS_CLIENT)
    if not server:
        ctx.check_hostname, ctx.verify_mode = False, ssl.CERT_NONE
    ctx.maximum_version = ssl.TLSVersion.TLSv1_2  # TLS 1.3에는 익명 암호가 없다
    ctx.set_ciphers("AECDH-AES256-SHA:@SECLEVEL=0")
    return ctx


class Sockets(unittest.TestCase):
    """끝난 연결은 서버를 켜 둔 채로도 바로 정리된다."""

    def test_finished_and_aborted_connections_release_the_socket(self):
        srv = socket.create_server(("127.0.0.1", 0))
        self.addCleanup(srv.close)

        def serve(server_closes):
            c = local_tls(True).wrap_socket(srv.accept()[0], server_side=True)
            c.recv(4096)
            c.sendall(b"HTTP/1.1 101 Switching Protocols\r\n\r\n")
            c.recv(4096)
            if server_closes:
                c.sendall(b"\x88\x00")
            try:
                while c.recv(4096):
                    pass
            except ConnectionResetError:  # 받을 것이 남은 채 닫으면 윈도우는 이렇게 알린다
                pass
            c.close()

        for server_closes, end in ((True, "finish"), (False, "abort")):
            t = threading.Thread(target=serve, args=(server_closes,), daemon=True)
            t.start()
            closed = threading.Event()
            with (
                mock.patch.object(
                    tr, "presign", lambda *a: (f"127.0.0.1:{srv.getsockname()[1]}", "/")
                ),
                mock.patch.object(tr.ssl, "create_default_context", lambda: local_tls(False)),
            ):
                conn = tr.Connection({}, None, lambda why, closed=closed: closed.set())
            getattr(conn, end)()
            self.assertTrue(closed.wait(5), end)
            OneAtATime.returned(self, conn.ws)
            t.join(5)
            self.assertFalse(t.is_alive(), end)


class Sent(unittest.TestCase):
    """보낸 초: 나간 소리는 그 직후에 끊겨도 보낸 것이다."""

    def test_sound_that_left_counts_even_if_the_connection_ends_right_after(self):
        for after in ("closed", "error"):
            ws = tr.WebSocket.__new__(tr.WebSocket)
            ws.lock, ws.out = threading.Condition(threading.Lock()), bytearray(b"mine")
            ws.queued, ws.sent = 4, 0
            ws.pushing, ws.pumping, ws.closed, ws.sending = False, True, False, None

            def send(data, ws=ws, after=after):
                if ws.sent:
                    raise ConnectionResetError
                ws.closed = after == "closed"
                ws.out += b"other"  # 그 사이 다른 스레드가 더한 것
                return len(data)

            ws.sock = mock.Mock(**{"send.side_effect": send})
            ws._push(4)
            self.assertEqual(ws.sent, 4)
            ws.closed = True
            self.assertRaises(ConnectionError, ws._push, 9)  # 못 나간 것은 오류다


class OneAtATime(unittest.TestCase):
    """한 연결의 TLS는 한 번에 한 스레드만 쓴다."""

    class Tls:
        """TLS인 척하는 계산기. 두 스레드가 동시에 들어오면 센다.

        풀 것이 없으면 ssl처럼 더 달라고 한다.
        """

        def __init__(self, coming, going):
            self.coming, self.going, self.inside, self.overlaps, self.uses = coming, going, 0, 0, 0

        def use(self, step):
            self.inside += 1
            self.uses += 1
            self.overlaps += self.inside > 1
            try:
                time.sleep(0.0005)  # 겹칠 틈을 넓힌다
                return step()
            finally:
                self.inside -= 1

        def do_handshake(self):
            pass

        def write(self, data):
            return self.use(lambda: self.going.write(data[:1000]))  # 조금씩만 받는다

        def read(self, n):
            data = self.use(lambda: self.coming.read(n))
            if not data and not self.coming.eof:
                raise tr.SSLWantReadError
            return data

    class Lock:
        """누가 잡고 있는지 아는 잠금. on이 False면 잠그지 않는다."""

        def __init__(self, on=True):
            self.lock, self.on, self.owner = threading.Condition(threading.Lock()), on, None

        def __enter__(self):
            if self.on:
                self.lock.acquire()
                self.owner = threading.get_ident()

        def __exit__(self, *_):
            if self.on:
                self.owner = None
                self.lock.release()

        def wait(self, sec):
            self.owner = None
            self.lock.wait(sec) if self.on else time.sleep(0.001)
            self.owner = threading.get_ident() if self.on else None

        def notify_all(self):
            if self.on:
                self.lock.notify_all()

    class Sock:
        """소켓이나 받아 둔 줄(raw)을 감싼다.

        잠금을 잡은 채 기다린 수(held)와, 쓰는 스레드가 있는데 닫은 수(early)를 센다.
        """

        def __init__(self, sock, lock):
            self.sock, self.lock, self.held, self.busy, self.early = sock, lock, 0, 0, 0

        def use(self, step, arg):
            if self.lock.owner == threading.get_ident():
                self.held += 1
                raise OSError("잠금을 잡은 채 기다린다")  # 그대로 두면 시험이 멈춘다
            self.busy += 1
            try:
                return step(arg)
            finally:
                self.busy -= 1

        def send(self, data):
            return self.use(self.sock.send, data)

        def recv(self, n):
            return self.use(self.sock.recv, n)

        def get(self):
            return self.use(lambda _: self.sock.get(), None)

        def close(self):
            self.early += self.busy > 0
            self.sock.close()

        def __getattr__(self, name):
            return getattr(self.sock, name)

    def play(self, on=True, cut=False):
        """세 스레드가 보내고 하나가 받는 사이 상대는 보내고, 묻고(ping), 끝에 끊는다.

        cut이면 그 도중에 우리가 닫는다. 반환: (TLS, 소켓, 상대가 받은 메시지, 우리가 받은 메시지).
        """
        srv, got, lock = socket.create_server(("127.0.0.1", 0)), [], self.Lock(on)
        self.addCleanup(srv.close)

        def peer():
            c, _ = srv.accept()
            with contextlib.suppress(OSError, IndexError), c, c.makefile("rb") as f:
                while f.readline().strip():
                    pass
                c.sendall(
                    b"HTTP/1.1 101 Switching Protocols\r\n\r\n\x82\x02ab"
                )  # 첫 메시지가 머리글에 붙어 온다
                while len(got) < 63 and len(h := f.read(2)) == 2:  # 보낸 60개와 ping의 답 3개
                    n = h[1] & 0x7F
                    n = int.from_bytes(f.read(2), "big") if n == 126 else n
                    mask, data = f.read(4), f.read(n)
                    got.append((h[0] & 15, bytes(b ^ mask[i % 4] for i, b in enumerate(data))))
                    c.sendall(
                        b"\x89\x01p"
                        if len(got) in (10, 20, 30)
                        else b"\x82\x7e\x01\x00" + b"x" * 256
                    )

        t = threading.Thread(target=peer, daemon=True)
        t.start()
        ctx = mock.Mock(
            **{
                "wrap_bio.side_effect": lambda coming, going, server_hostname: self.Tls(
                    coming, going
                )
            }
        )
        connect = socket.create_connection
        with (
            mock.patch.object(tr.ssl, "create_default_context", lambda: ctx),
            mock.patch.object(
                tr.socket, "create_connection", lambda *a: self.Sock(connect(*a), lock)
            ),
        ):
            ws = tr.WebSocket(f"127.0.0.1:{srv.getsockname()[1]}", "/")
            ws.lock, ws.raw = lock, self.Sock(ws.raw, lock)
            read = []

            def reader():
                try:
                    while True:
                        read.append(ws.recv())
                except OSError:
                    ws.close()

            def writer(k):
                try:
                    for _ in range(20):
                        ws.send(bytes([k]) * 5000)
                except OSError:  # 빠진 메시지는 아래에서 센다
                    pass

            threads = [threading.Thread(target=writer, args=(k,), daemon=True) for k in range(3)]
            threads.append(threading.Thread(target=reader, daemon=True))
            for x in threads:
                x.start()
            if cut:
                threads[0].join(0.1)
                self.assertTrue(threads[0].is_alive() or not on)  # 보내는 도중이다
                ws.close()
            for x in (*threads, *([] if cut else [t])):
                x.join(20)
                self.assertFalse(x.is_alive())
        self.returned(ws)
        ws.sock.held += ws.raw.held
        return ws.tls, ws.sock, got, read

    def returned(self, ws):
        end = time.monotonic() + 5
        while ws.sock.fileno() != -1 and time.monotonic() < end:
            time.sleep(0.01)
        self.assertEqual(ws.sock.fileno(), -1)  # 운영체제가 소켓을 돌려받았다

    def check(self, tls, sock):
        self.assertEqual((tls.overlaps, sock.held), (0, 0))
        if os.name != "nt":  # 윈도우는 닫아야 막힌 스레드가 깨어난다
            self.assertEqual(sock.early, 0)

    def test_reads_and_writes_never_overlap_and_nobody_waits_with_the_lock(self):
        tls, sock, got, read = self.play()
        self.check(tls, sock)
        self.assertGreater(tls.uses, 300)
        self.assertEqual(sorted(d[0] for op, d in got if op == 2), [0] * 20 + [1] * 20 + [2] * 20)
        self.assertTrue(
            all(len(d) == 5000 and len(set(d)) == 1 for op, d in got if op == 2)
        )  # 메시지가 서로 섞이지 않는다
        self.assertEqual([d for op, d in got if op == 10], [b"p"] * 3)
        self.assertEqual((read[0], len(read)), ((2, b"ab"), 61))

    def test_closing_in_the_middle_does_not_overlap_either(self):
        for _ in range(5):
            self.check(*self.play(cut=True)[:2])

    def test_this_check_fails_without_the_lock(self):
        self.assertGreater(self.play(on=False, cut=True)[0].overlaps, 0)


class LastWords(unittest.TestCase):
    def test_the_reason_survives_a_forced_cut(self):
        """이유를 알리고 곧바로 강제로 끊겨도(RST) 이유와 마지막 결과를 받는다.

        그 사이 다른 스레드가 잠금을 잡고 있어도 된다. 윈도우는 강제로 끊기면 아직 읽지 않은
        내용을 버린다. 리눅스는 버리지 않아 CI에서는 고치기 전에도 통과한다.
        """
        srv = socket.create_server(("127.0.0.1", 0))
        self.addCleanup(srv.close)

        def frame(d):
            return b"\x82\x7e" + len(d).to_bytes(2, "big") + d

        result = tr.encode_event(
            json.dumps({"Transcript": {"Results": [{"ResultId": "r"}]}}).encode(),
            {":message-type": "event", ":event-type": "TranscriptEvent"},
        )
        reason = tr.encode_event(
            b"{}", {":message-type": "exception", ":exception-type": "AccessDeniedException"}
        )
        say, cut = threading.Event(), threading.Event()

        def serve():
            c = local_tls(True).wrap_socket(srv.accept()[0], server_side=True)
            c.recv(4096)
            c.sendall(b"HTTP/1.1 101 Switching Protocols\r\n\r\n")
            select.select([c], [], [], 5)  # 소리가 왔지만 읽지 않는다: 그래서 닫으면 강제로 끊긴다
            say.wait(5)
            for d in (result, reason):  # 따로 온다: 결과를 푸는 사이에 온 이유도 놓치지 않아야 한다
                c.sendall(frame(d))
                time.sleep(0.05)
            c.close()
            cut.set()

        threading.Thread(target=serve, daemon=True).start()
        results, why, closed = [], [], threading.Event()
        with (
            mock.patch.object(tr, "presign", lambda *a: (f"127.0.0.1:{srv.getsockname()[1]}", "/")),
            mock.patch.object(tr.ssl, "create_default_context", lambda: local_tls(False)),
        ):
            conn = tr.Connection({}, results.append, lambda k: (why.append(k), closed.set()))
        conn.send(bytes(tr.PIECE))
        with conn.ws.lock:
            # 다른 스레드가 아직 못 보낸 것. 받는 스레드가 대신 보내다 오류로 끝나면 안 된다
            conn.ws.out += b"x"
            say.set()
            self.assertTrue(cut.wait(5))
            time.sleep(0.05)
        self.assertTrue(closed.wait(5))
        self.assertEqual((why, len(results)), ([tr.DENIED], 1))


class Closing(unittest.TestCase):
    def test_only_a_normal_close_after_the_end_signal_is_normal(self) -> None:
        for ending, body, want in (
            (True, tr.NORMAL, None),
            (True, b"\x03\xf3", tr.NETWORK),  # 1011: 서버 오류
            (True, None, tr.NETWORK),  # 닫는다는 말 없이 끊김
            (False, tr.NORMAL, tr.NETWORK),
        ):
            conn, closed = tr.Connection.__new__(tr.Connection), mock.Mock()
            conn.ws, conn.ending, conn.on_close = mock.Mock(dead=False), ending, closed
            conn.ws.recv.side_effect = [(8, body)] if body else ConnectionError
            conn._read(threading.Event())
            closed.assert_called_once_with(want)


if __name__ == "__main__":
    unittest.main()
