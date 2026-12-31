// 방송을 실제 시계로 돌린다. 말하는 동안 다음 말을 AI에게 미리 묻고, 채팅 정리는 따로 나란히 묻는다. 어느 쪽도 다른 쪽을 기다리지 않는다.
import { Show, N } from "./core.js";

const json = (text) => {
  try {
    return JSON.parse(text.slice(text.indexOf("{"), text.lastIndexOf("}") + 1));
  } catch {
    return null;
  }
};
const mean = (old, x) => (old ? old * 0.6 + x * 0.4 : x);

export class Live {
  /**
   * @param input 상품, 이야기, 사담, 단골  @param opt {minutes, crowd: 지어낸 손님들의 채팅, seed: 같은 순서로 다시 낼 때 쓰는 수}
   * @param ai (role, prompt, signal) => Promise<글>. signal이 울리면 그 답은 버린다  @param on {line, idle, air(방송이 켜짐), rest({pose, sec}), change, end, error}
   * @param voice null이거나 {play(글, 소리가 나기 시작하면(길이 초), 끝나면, 못 내면, {energy: 기운 0~1, 1이 평소}), ready(곧 할 말들), made(글들) => 다 만들었는지, stop()}. 소리를 켰을 때만 있다.
   */
  constructor(input, opt, ai, on) {
    this.show = new Show(input, {
      minutes: opt.minutes,
      live: true,
      seed: opt.seed ?? 1 + Math.floor(Math.random() * 1e6),
    });
    this.fixed = this.show.fixed();
    this.ai = ai;
    this.on = on;
    this.crowd = (opt.crowd ?? []).filter((e) => e.t < this.show.end - 12);
    this.t = 0;
    this.last = 0;
    this.line = null;
    this.quietFrom = 0;
    this.took = { bot: 0, host: 0 };
    this.count = { bot: 0, host: 0 };
    this.busy = { bot: false, host: false };
    this.id = 0;
    this.over = false;
    this.fails = 0;
    this.hold = 0;
    this.still = 0; // 이때까지 쉰다
    this.inner = false; // 한 이야기 안에서 문장 사이를 띄우는 중인지
    this.mute = 0; // 말을 끊고 이때까지는 무슨 일이 있어도 멈춰 있는다
    this.leaving = false; // 보는 사람이 자리를 비웠는지
    this.aired = false; // 첫 이야기가 준비되어 방송이 켜졌는지
    this.warm = false; // 목소리가 켜져서 소리가 나기 시작했는지
    this.lag = 1.5; // 미리 만들어 두지 못한 말을 시켰을 때 소리가 나기까지 요즘 걸리는 시간
    this.show.voiced = (text) => !this.warm || this.made([text]);
  }
  play(voice) {
    if (voice !== this.voice) this.warm = false;
    this.voice = voice;
    this.leaving = false;
    this.fails = 0;
    this.hold = 0;
    this.last = performance.now();
    this.timer ??= setInterval(() => this.tick(), 120);
    this.tick();
  }
  pause() {
    clearInterval(this.timer);
    this.timer = null;
    this.voice?.stop();
    if (this.line && this.voice) {
      this.shown(this.line);
      this.line.until = this.t + 0.3;
    }
  }
  /** 보는 사람이 자리를 비웠다. 하던 문장까지만 말하고 멈춘다. 준비 중이면 준비는 마치되 켜지 않는다. play()로 이어 간다. */
  leave() {
    this.leaving = true;
  }
  get running() {
    return Boolean(this.timer);
  }
  /** 소리를 켜거나 끈다. 하던 문장은 글자 길이만큼의 시간으로 마저 센다. */
  setVoice(v) {
    if (this.voice && !v) this.voice.stop();
    if (v !== this.voice) this.warm = false;
    this.voice = v;
    if (this.line) {
      this.shown(this.line);
      this.line.until = Math.max(this.t + 0.5, this.line.end);
    }
  }

  /** 이 글들의 소리가 다 만들어져 있는지. */
  made(texts) {
    return !this.voice?.made || this.voice.made(texts);
  }

  push(e) {
    this.show.push({ ...e, t: this.t });
    if (e.type !== "chat") this.ready();
    this.on.change();
  }
  finish() {
    this.show.end = Math.min(this.show.end, this.t + 24);
    this.crowd = [];
  }

  tick() {
    const now = performance.now();
    this.t += Math.min(1.5, (now - this.last) / 1000);
    this.last = now;
    if (this.over) return;
    if (!this.aired && !this.prepare()) return;
    const s = this.show.s;
    let heard = false;
    while (this.crowd.length && this.crowd[0].t <= this.t && s.lines.length) {
      this.show.push(this.crowd.shift());
      heard = true;
    }
    if (heard) this.on.change();
    // 값을 묻는 글은 AI를 기다리지 않는다. 잇달아 오는 글을 묶으려고 조금만 두었다가 답한다.
    if (this.show.fresh().some((c) => this.t - c.t > 1.5)) {
      const keep = s.now;
      s.now = this.t;
      this.show.instant(this.show.fresh());
      s.now = keep;
    }
    if (this.line?.until !== undefined && this.t >= this.line.until)
      this.done();
    if (this.voice && now - (this.readied ?? 0) > 400) this.ready();
    this.breakIn();
    if (this.leaving && !this.line) {
      this.pause();
      return this.on.change();
    }
    this.sort();
    this.think();
    if (!this.line) this.next();
  }
  /** 첫 이야기의 글과 소리가 다 될 때까지는 방송을 켜지 않고 시계도 세워 둔다. 켜도 되면 true. */
  prepare() {
    const { show } = this,
      now = performance.now();
    this.t = 0;
    if (show.s.job) show.turnOver(); // 첫 이야기를 받았으면 소리를 만드는 동안 다음 이야기도 부탁한다
    this.think();
    if (!show.s.queue.length) return false;
    this.wrote ??= now;
    // 목소리가 켜지는 데 걸리는 시간은 컴퓨터마다 다르다. 다 될 때까지 켜지 않고, 끝내 안 되면 알리고 자막으로 켠다.
    if (!this.made(show.s.queue.map((q) => q.text))) {
      if (now - (this.readied ?? 0) > 1000) this.ready(); // 켜지는 동안 못 만든 것을 다시 시킨다
      if (now - this.wrote < N.prep * 1000) return false;
      this.setVoice(null);
      this.on.error("voice");
    }
    if (this.leaving) return false;
    this.aired = true;
    this.on.air?.();
    return true;
  }
  rest() {
    return Math.max(
      0,
      (this.line ? (this.line.until ?? this.line.end) : this.still) - this.t,
    );
  }

  /** 다음 말의 소리가 아직이면 만드는 데 걸리는 만큼 먼저 시킨다. 다 쉬고 나서 시키면 쉰 시간에 만드는 시간이 더해져 길게 조용하다. */
  early() {
    const { queue, job } = this.show.s,
      next = queue[0] ?? job?.lines[0];
    return this.voice && this.warm && next && !this.made([next.text])
      ? this.lag
      : 0;
  }
  /** 다음 문장을 꺼내 말한다. */
  next() {
    if (this.t < this.mute) return;
    // 한 이야기가 끝나면 쉰다. 답이 준비되거나 일이 생기면 일찍 말한다.
    if (
      this.t < this.still - this.early() &&
      !(this.inner
        ? this.show.pending(this.t)?.how === "바로"
        : this.show.wake(this.t))
    )
      return;
    this.still = 0;
    const s = this.show.s,
      line = this.show.say(this.t);
    if (line === false) return this.end();
    if (!line) {
      if (!this.waiting) {
        this.waiting = true;
        this.quietFrom = this.t;
        this.on.idle();
      }
      if (!s.lines.length || s.bye) return;
      // 다 쉬었는데도 할 말이 없으면 미뤄 둔 이야기나 승인한 이야기를 꺼낸다.
      const late = this.t - (s.lines.at(-1)?.end ?? this.quietFrom);
      if (late > N.dead && (this.show.resume() || this.show.filler(this.t)))
        this.next();
      return;
    }
    this.waiting = false;
    this.line = line;
    line.id ??= ++this.id;
    // 방송 중에 켠 목소리는 첫 소리가 만들어질 때까지 자막으로 잇는다. 기다리면 그동안 방송이 멈춘 것처럼 보인다.
    const was = this.warm,
      made = this.made([line.text]),
      from = performance.now();
    if (this.voice && (was || made)) {
      this.warm = true;
      this.voice.play(
        line.text,
        (sec) => {
          if (!made)
            this.lag = Math.min(
              4,
              mean(this.lag, (performance.now() - from) / 1000),
            );
          if (this.line === line) this.shown(line, sec);
        },
        () => {
          if (this.line === line) this.done();
          if (this.running) this.tick();
        },
        () => {
          this.setVoice(null);
          this.on.error("voice");
        },
        { energy: line.energy },
      );
      this.ready();
    } else {
      this.shown(line);
      line.until = line.end;
      this.ready();
    }
    this.on.change();
  }
  /** 급한 일이 생겼으면 하던 문장을 끊는다. 한 박자 멈춘 뒤 next()가 그 일을 알린다. */
  breakIn() {
    const l = this.line;
    if (!l?.shown || this.leaving) return;
    if (!this.show.breaking(l, this.t, l.end - this.t)) return;
    const { t, texts } = this.show.cutting(this.t);
    if (!this.made(texts) && this.t - t < N.cutWait) return;
    this.voice?.stop();
    this.show.breakOff(l, this.t, (this.t - l.start) / (l.end - l.start));
    l.end = +this.t.toFixed(2);
    this.line = null;
    this.still = 0;
    this.mute = this.t + this.show.cutRest();
    this.on.change();
  }
  /** 소리가 정말 나기 시작한 때에 자막을 바꾼다. sec은 소리의 길이. */
  shown(line, sec) {
    if (line.shown) return;
    line.shown = true;
    const long = sec ?? line.end - line.start;
    line.start = +this.t.toFixed(2);
    line.end = +(this.t + long).toFixed(2);
    this.on.line(line);
  }
  /** 곧 할 말의 소리를 미리 만들어 두게 한다. */
  ready() {
    this.readied = performance.now();
    this.voice?.ready([
      ...this.show
        .soon(this.t)
        .slice(0, 6)
        .map((q) => q.text),
      ...(this.aired ? [this.show.oops()] : []),
    ]);
  }
  done() {
    const l = this.line;
    if (!l) return;
    const real = this.t - l.start;
    if (this.voice && real > 0.8)
      N.cps = Math.min(9, Math.max(4, mean(N.cps, l.text.length / real)));
    l.end = +this.t.toFixed(2);
    this.line = null;
    const rest = this.show.breathe(this.t);
    this.inner = !rest;
    this.still = this.t + (rest ? rest.sec : this.show.gap(this.t));
    if (rest?.sec > 1) this.on.rest?.(rest);
  }

  /** 관리봇: 새 채팅이 오면 정리한다. 한 번에 하나만 부른다. */
  async sort() {
    const show = this.show,
      s = show.s;
    if (
      this.busy.bot ||
      !show.unread().length ||
      !this.running ||
      performance.now() < this.hold
    )
      return;
    const wait = show.unread();
    if (this.t - wait[0].t < 0.6 && wait.length < 4) return; // 잇달아 오는 글을 한 번에 묶는다
    this.busy.bot = true;
    const from = (this.sorting = performance.now());
    let a = null;
    try {
      a = json(await this.ai("bot", show.botTurn()));
      this.count.bot++;
      this.took.bot = mean(this.took.bot, (performance.now() - from) / 1000);
    } catch (e) {
      this.fail(e);
    }
    const keep = s.now;
    s.now = this.t;
    show.sort(a);
    s.now = keep;
    this.ready();
    s.calls.bot++;
    this.busy.bot = false;
    this.on.change();
    if (this.over) {
      show.sweep();
      this.on.change();
    }
  }

  /** 솔이: 하던 말이 끝나기 전에 다음 말을 받아 둔다. */
  async think() {
    const show = this.show,
      took = this.took.host || 6;
    if (!this.running || performance.now() < this.hold) return;
    if (this.busy.host) {
      // 이야기를 부탁한 지 얼마 안 됐거나 그 답이 너무 늦는데 물음이 오면, 그 부탁은 물리고 답부터 부탁한다.
      const spent = (performance.now() - this.asked) / 1000;
      if ((spent > took * 0.6 && spent < took * 1.5) || !show.overtake(this.t))
        return;
      this.stop.abort();
      this.busy.host = false;
    }
    const left =
      this.rest() + show.s.queue.reduce((n, q) => n + q.text.length / N.cps, 0);
    // 마음을 털어놓은 글과 위험할지 모르는 글은 관리봇이 먼저 읽는다. 그동안 할 말이 남아 있을 때만 기다린다.
    if (
      this.busy.bot &&
      left > took &&
      show.fresh().some((c) => show.pressing(c)) &&
      performance.now() - this.sorting < 5000
    )
      return;
    N.took = Math.max(2.5, took);
    N.ai = Math.max(N.took, left - this.rest() - N.voice);
    // 하던 이야기가 끝나기 전에 다음 것을 부탁한다. 쉬는 시간까지 더해 한 번 고쳐 쓰게 해도 끊기지 않을 만큼이다.
    let prompt = show.want(
      this.t,
      this.rest(),
      this.aired ? Math.max(6, took * 2.2 - N.pause.이야기[0]) : Infinity,
    );
    if (!prompt) return;
    this.busy.host = true;
    this.ready();
    const stop = (this.stop = new AbortController());
    while (prompt) {
      const from = (this.asked = performance.now());
      let a = null;
      try {
        a = json(await this.ai("host", prompt, stop.signal));
        this.count.host++;
        if (stop.signal.aborted) return;
        if (this.fails) this.on.calm?.();
        this.fails = 0;
        this.took.host = mean(
          this.took.host,
          (performance.now() - from) / 1000,
        );
      } catch (e) {
        if (stop.signal.aborted) return;
        this.busy.host = false;
        show.s.asking = null;
        show.s.draft = null;
        this.fail(e);
        return;
      }
      const keep = show.s.now;
      prompt = show.got(this.t, a);
      show.s.now = keep;
    }
    this.busy.host = false;
    this.ready();
    this.on.change();
  }
  /** 못 부르면 잠깐 쉬었다가 다시 부른다. 허락이 없거나 잇달아 세 번 안 되면 멈추고 알린다. */
  fail(e) {
    const code = e?.code ?? "unknown";
    this.fails++;
    this.hold = performance.now() + (code === "rate_limited" ? 8000 : 1500);
    if (this.fails >= 3 || ["not_granted", "sampling_disabled"].includes(code))
      this.pause();
    this.on.error(code, this.running);
  }

  /** 방송이 끝났다. 끝인사를 하는 동안 온 글까지 정리한 다음 브리핑을 낸다. */
  async end() {
    this.over = true;
    clearInterval(this.timer);
    this.timer = null;
    this.on.change();
    if (this.show.unread().length && !this.busy.bot) {
      try {
        const a = json(await this.ai("bot", this.show.botTurn()));
        this.count.bot++;
        if (a) this.show.sort(a);
      } catch {
        /* 못 부르면 남은 글은 답하지 못한 것으로 남는다 */
      }
    }
    this.show.sweep();
    this.on.change();
    this.on.end();
  }
}
