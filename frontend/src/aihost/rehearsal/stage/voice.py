"""솔이 목소리. 글을 받아 이 컴퓨터에서 소리를 만든다. serve.mjs가 켜고 끈다. 지금 할 말(now)이 오면 미리 만들던 말은 한 단계만 마치고 비켜 준다."""
import http.server, io, json, os, sys, threading, time, wave
import numpy as np
from supertonic import TTS

PORT, MODEL = int(sys.argv[1]), sys.argv[2]


def awake():
    """윈도우는 창이 없는 프로그램을 느린 코어로 보낸다. 그러지 말라고 알린다."""
    import ctypes
    class State(ctypes.Structure): _fields_ = [("version", ctypes.c_ulong), ("control", ctypes.c_ulong), ("state", ctypes.c_ulong)]
    k = ctypes.windll.kernel32; k.GetCurrentProcess.restype = ctypes.c_void_p
    x = State(1, 1, 0); return k.SetProcessInformation(ctypes.c_void_p(k.GetCurrentProcess()), 4, ctypes.byref(x), ctypes.sizeof(x))


if sys.platform == "win32" and os.environ.get("AWAKE", "1") == "1": awake() or print("느린 코어를 막지 못함", file=sys.stderr, flush=True)
NAMES = ["F1", "F2", "F3", "F4", "F5", "M1", "M2", "M3", "M4", "M5"]
T = TTS(model_dir=MODEL, auto_download=False, intra_op_num_threads=int(os.environ.get("THREADS", "2")))
styles, turn, me = {}, threading.Condition(), threading.local()
wait, busy = 0, False  # 기다리거나 만드는 중인 급한 말의 수, 지금 계산하는 중인지


class Step:
    """모델 계산 한 단계. 한 번에 하나만 돌고, 급한 말이 있으면 미리 만들던 말은 기다린다."""
    def __init__(self, real): self.real = real
    def __getattr__(self, k): return getattr(self.real, k)
    def run(self, *a):
        global busy
        with turn:
            turn.wait_for(lambda: not busy and (me.now or not wait)); busy = True
        try: return self.real.run(*a)
        finally:
            with turn: busy = False; turn.notify_all()


for k in ("dp_ort", "text_enc_ort", "vector_est_ort", "vocoder_ort"): setattr(T.model, k, Step(getattr(T.model, k)))


def make(text, name, now=False):
    global wait
    me.now = now
    if now:
        with turn: wait += 1
    try:
        a = time.time()
        style = styles.get(name) or styles.setdefault(name, T.get_voice_style(name))
        w, _ = T.synthesize(text, voice_style=style, total_steps=5, speed=1.05, lang="ko")
        w = np.asarray(w).reshape(-1)
        # 앞뒤의 조용한 곳을 잘라 말 사이가 벌어지지 않게 한다. 쉼표에서 나눈 앞쪽은 더 바짝 자른다.
        on = np.flatnonzero(np.abs(w) > 0.01)
        if on.size:
            w = w[max(0, on[0] - int(0.04 * T.sample_rate)) : on[-1] + int((0.25 if text[-1] in ".!?~" else 0.12) * T.sample_rate)]
        b = io.BytesIO()
        with wave.open(b, "wb") as f:
            f.setnchannels(1); f.setsampwidth(2); f.setframerate(T.sample_rate)
            f.writeframes((np.clip(w, -1, 1) * 32767).astype("<i2").tobytes())
        print(json.dumps({"만든 초": round(time.time() - a, 2), "소리 초": round(w.size / T.sample_rate, 2), "글자": len(text), "급함": now, "목소리": name}, ensure_ascii=False), flush=True)
        return b.getvalue()
    finally:
        if now:
            with turn: wait -= 1; turn.notify_all()


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass

    def do_POST(self):
        code, d = 400, b""
        try:
            q = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            if q["voice"] in NAMES and 0 < len(q["text"]) <= 300:
                code, d = 200, make(q["text"], q["voice"], q.get("now") is True)
        except Exception as e:
            print("오류", type(e).__name__, str(e)[:200], file=sys.stderr, flush=True); code = 500
        self.send_response(code); self.send_header("Content-Type", "audio/wav"); self.send_header("Content-Length", str(len(d))); self.end_headers(); self.wfile.write(d)


make("안녕하세요.", "F1")
server = http.server.ThreadingHTTPServer(("127.0.0.1", PORT), H)
print("준비됨", flush=True)
threading.Thread(target=lambda: (sys.stdin.read(), os._exit(0)), daemon=True).start()  # 켠 프로그램이 꺼지면 같이 꺼진다
server.serve_forever()
