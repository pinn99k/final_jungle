// 방송을 실제 시계로 돌린다. 말하는 동안 다음 말을 AI에게 미리 묻고, 채팅 정리는 따로 나란히 묻는다.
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
   * @param input 상품, 이야기, 사담, 단골  @param opt {minutes, crowd: 지어낸 손님들의 채팅}
   * @param ai (role, prompt) => Promise<글>  @param on {line, idle, change, end, error}
   * @param voice null이거나 {play(lines, start, done), stop()}. 소리를 켰을 때만 있다.
   */
  constructor(input, opt, ai, on) {
    this.show = new Show(input, {
      minutes: opt.minutes,
      live: true,
      seed: 1 + Math.floor(Math.random() * 1e6),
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
  }
  play(voice) {
    this.voice = voice;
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
    if (this.line && this.voice) this.line.until = this.t + 0.3;
  }
  get running() {
    return Boolean(this.timer);
  }
  /** 소리를 켜거나 끈다. 하던 문장은 글자 길이만큼의 시간으로 마저 센다. */
  setVoice(v) {
    if (this.voice && !v) this.voice.stop();
    this.voice = v;
    if (this.line) this.line.until = Math.max(this.t + 0.5, this.line.end);
  }

  push(e) {
    this.show.push({ ...e, t: this.t });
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
    const s = this.show.s;
    let heard = false;
    // 첫 말이 나오기 전에는 방송 시계를 세워 둔다.
    if (!s.lines.length && !this.line) this.t = 0;
    while (this.crowd.length && this.crowd[0].t <= this.t && s.lines.length) {
      this.show.push(this.crowd.shift());
      heard = true;
    }
    if (heard) this.on.change();
    if (this.line?.until !== undefined && this.t >= this.line.until)
      this.done();
    this.sort();
    this.think();
    if (!this.line) this.next();
  }
  rest() {
    return this.line
      ? Math.max(0, (this.line.until ?? this.line.end) - this.t)
      : 0;
  }

  /** 다음 문장을 꺼내 말한다. */
  next() {
    const line = this.show.say(this.t);
    if (line === false) return this.end();
    if (!line) {
      if (!this.waiting) {
        this.waiting = true;
        this.quietFrom = this.t;
        this.on.idle();
      }
      // 답이 오는 데 더 걸릴 것 같으면 누구의 글을 보는지 한마디 한다.
      const left = this.busy.host
        ? this.took.host - (performance.now() - this.asked) / 1000
        : (this.busy.bot ? this.took.bot : 0) + this.took.host;
      if (this.t - this.quietFrom > 0.4 && this.show.cover(this.t, left))
        return this.next();
      if (
        this.show.s.lines.length &&
        this.t - this.quietFrom > (this.fails ? 1.5 : 4) &&
        !this.show.s.closed &&
        this.show.filler(this.t)
      )
        this.next();
      return;
    }
    this.waiting = false;
    this.line = line;
    line.id ??= ++this.id;
    if (this.voice) {
      const ahead = this.show.s.queue;
      for (const q of ahead) q.id ??= ++this.id;
      this.voice.play(
        [line, ...ahead].map((x) => ({ id: x.id, text: x.text })),
        () => {
          if (this.line === line) this.done();
          this.tick();
        },
        () => {
          this.setVoice(null);
          this.on.error("voice");
        },
      );
    } else line.until = line.end;
    this.on.line(line);
    this.on.change();
  }
  done() {
    const l = this.line;
    if (!l) return;
    const real = this.t - l.start;
    if (this.voice && real > 0.8)
      N.cps = Math.min(9, Math.max(4, mean(N.cps, l.text.length / real)));
    l.end = +this.t.toFixed(2);
    this.line = null;
  }

  /** 관리봇: 새 채팅이 오면 정리한다. 한 번에 하나만 부른다. */
  async sort() {
    const show = this.show,
      s = show.s;
    if (
      this.busy.bot ||
      !show.fresh().length ||
      !this.running ||
      performance.now() < this.hold
    )
      return;
    const oldest = show.fresh()[0];
    if (this.t - oldest.t < 0.6 && show.fresh().length < 4) return; // 잇달아 오는 글을 한 번에 묶는다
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
    const show = this.show;
    if (this.busy.host || !this.running || performance.now() < this.hold)
      return;
    const lead = Math.min(20, Math.max(3.5, this.took.host * 1.2 + 0.5)),
      left =
        this.rest() +
        show.s.queue.reduce((n, q) => n + q.text.length / N.cps, 0);
    // 채팅을 정리하는 중이면 조금 기다렸다가, 정리된 것을 보고 고르게 한다.
    if (
      (this.busy.bot || show.fresh().length) &&
      show.s.lines.length &&
      (left > lead * 0.6 ||
        (show.fresh().some((c) => show.pressing(c)) &&
          performance.now() - (this.sorting ?? 0) < 4000))
    )
      return;
    N.ai = Math.max(2.5, lead - 1);
    let prompt = show.want(this.t, this.rest(), lead);
    if (!prompt) return;
    this.busy.host = true;
    while (prompt) {
      const from = (this.asked = performance.now());
      let a = null;
      try {
        a = json(await this.ai("host", prompt));
        this.count.host++;
        if (this.fails) this.on.calm?.();
        this.fails = 0;
        this.took.host = mean(
          this.took.host,
          (performance.now() - from) / 1000,
        );
      } catch (e) {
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
    if (this.show.fresh().length && !this.busy.bot) {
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
