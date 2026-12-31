// 솔이의 목소리. 이 컴퓨터의 Supertonic 3이 만든 소리를 받아 튼다(serve.mjs의 /voice). 다음에 할 말은 미리 만들어 둔다.
const DIGIT = ["", "일", "이", "삼", "사", "오", "육", "칠", "팔", "구"], HOUR = ["", "한", "두", "세", "네", "다섯", "여섯", "일곱", "여덟", "아홉", "열", "열한", "열두"];
const TEN = ["", "열", "스물", "서른", "마흔", "쉰", "예순", "일흔", "여든", "아흔"], own = (n) => (n === 20 ? "스무" : TEN[Math.floor(n / 10)] + HOUR[n % 10]);
const four = (n) => [["천", 1000], ["백", 100], ["십", 10], ["", 1]].map(([u, v]) => { const d = Math.floor(n / v) % 10; return d ? (d === 1 && u ? "" : DIGIT[d]) + u : ""; }).join("");
/** 129000 → 십이만 구천 */
export function count(n) {
  if (!n) return "영"; const man = Math.floor(n / 10000), low = n % 10000;
  return [man ? (man === 1 ? "만" : `${four(man)}만`) : "", low ? four(low) : ""].filter(Boolean).join(" ");
}
const UNIT = { cm: "센티미터", mm: "밀리미터", kg: "킬로그램", g: "그램", L: "리터", "%": "퍼센트" };
const ABC = Object.fromEntries("A에이 B비 C씨 D디 E이 F에프 G지 H에이치 I아이 J제이 K케이 L엘 M엠 N엔 O오 P피 Q큐 R알 S에스 T티 U유 V브이 W더블유 X엑스 Y와이 Z제트".split(" ").map((x) => [x[0], x.slice(1)]));
/** 자막은 그대로 두고 소리 낼 때만 숫자와 영어 글자를 풀어 쓴다. */
export function readable(text) {
  return text
    .replace(/\d{2,4}-\d{3,4}-\d{4}/g, (x) => x.split("-").map((y) => [...y].map((d) => (d === "0" ? "공" : DIGIT[d])).join("")).join(", "))
    .replace(/(\d{1,2})시(?!간)/g, (x, h) => (HOUR[h] ? `${HOUR[h]} 시` : x))
    .replace(/(?<![\d,.])([1-9]\d?)(시간|개(?!월)|명|벌|장|번|가지|켤레|마리|분께|살)/g, (x, n, u) => `${own(+n)} ${u}`)
    .replace(/(\d[\d,]*)(\.\d+)?\s?(cm|mm|kg|g|L|%)?(?![A-Za-z])/g, (x, a, b, u) => { const n = Number(a.replace(/,/g, "")); return n > 99999999 ? x : count(n) + (b ? ` 점 ${[...b.slice(1)].map((d) => DIGIT[d] || "영").join("")}` : "") + (u ? ` ${UNIT[u]}` : "") + (/,$/.test(a) ? "," : ""); })
    .replace(/XXL/g, "투엑스라지").replace(/XL/g, "엑스라지").replace(/[A-Z]/g, (x) => ABC[x]);
}

export const VOICES = { F1: "여자 1", F2: "여자 2", F3: "여자 3", F4: "여자 4", F5: "여자 5", M1: "남자 1", M2: "남자 2", M3: "남자 3", M4: "남자 4", M5: "남자 5" };
let ctx = null, voice = "F1", turn = 0, src = null, bad = 0, busy = false, line = [];
const sounds = new Map(), done = new Set(), name = (text) => `${voice}|${text}`;

async function make(text, v, now) {
  const r = await fetch("/voice", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ text: readable(text), voice: v, now }), signal: AbortSignal.timeout(20000) });
  if (!r.ok) throw new Error(`소리 ${r.status}`); return ctx.decodeAudioData(await r.arrayBuffer());
}
/** 곧 할 말의 소리를 하나씩 만들어 둔다. */
async function run() {
  if (busy) return; busy = true;
  for (let x; (x = line.shift()); ) await make(x.text, x.voice).then((b) => { done.add(x.key); x.ok(b); }, (e) => { sounds.delete(x.key); x.no(e); });
  busy = false;
}
function get(text) {
  const key = name(text); if (sounds.has(key)) return;
  const p = new Promise((ok, no) => line.push({ key, text, voice, ok, no })); p.catch(() => {});
  done.delete(key); sounds.set(key, p); if (sounds.size > 60) sounds.delete(sounds.keys().next().value); run();
}
/** 긴 문장은 숨 쉴 만한 곳에서 둘로 나눈다. 앞쪽을 말하는 동안 뒤쪽을 만들어 첫소리를 당긴다. */
export function halves(t) {
  const at = t.length < 26 ? [] : [...t.matchAll(/(,|[가-힣](?:고|서|면|데|니까|라|며|지만|도록)) (?=\S)/g)].map((m) => m.index + m[0].length).filter((i) => i > 8 && t.length - i > 8);
  if (!at.length) return [t]; const i = at.reduce((a, b) => (Math.abs(b - t.length / 2) < Math.abs(a - t.length / 2) ? b : a)); return [t.slice(0, i).trim(), t.slice(i)];
}
/** 지금 할 말의 소리들. 만들어 두었거나 만드는 중이면 그것을 쓰고, 아니면 다른 것보다 먼저 만든다. */
function now(text) {
  const key = name(text), at = line.findIndex((x) => x.key === key), v = voice;
  if (at >= 0) { line.splice(at, 1); sounds.delete(key); }
  if (sounds.has(key)) return [sounds.get(key)];
  let last = Promise.resolve(); return halves(text).map((x) => { last = last.then(() => make(x, v, true)); last.catch(() => {}); return last; });
}
export async function open() { ctx ??= new AudioContext(); await ctx.resume(); await make("안녕하세요.", voice, true); }
export function choose(v) { if (VOICES[v]) voice = v; }
export function stop() { turn++; try { src?.stop(); } catch { /* 이미 끝난 소리 */ } src = null; }
/** 곧 할 말. 그사이 안 하게 된 말은 만들지 않는다. */
export function ready(texts) { const keep = new Set(texts.map(name)); line = line.filter((x) => keep.has(x.key) || !sounds.delete(x.key)); for (const x of texts) get(x); }
/** 이 말들의 소리를 다 만들어 두었는지. */
export const made = (texts) => texts.every((x) => done.has(name(x)));
/** 한 문장을 말한다. 한 번 못 만들면 그 문장은 자막으로만 넘어가고, 잇달아 두 번이면 못 낸다고 알린다. */
export async function play(text, start, done, fail) {
  stop(); const my = turn, all = now(text); let i = 0;
  const next = async () => {
    try {
      const b = await all[i]; if (my !== turn) return; if (ctx.state !== "running") await ctx.resume();
      let over = false; const end = () => { if (my !== turn || over) return; over = true; if (++i < all.length) next(); else done(); };
      src = ctx.createBufferSource(); src.buffer = b; src.connect(ctx.destination); src.onended = end; src.start(); setTimeout(end, b.duration * 1000 + 1500);
      // 블루투스 이어폰처럼 소리가 늦게 나는 기계에서는 그만큼 기다렸다가 자막을 바꾼다.
      if (!i) { bad = 0; const sec = b.duration * (all.length > 1 ? text.length / halves(text)[0].length : 1); setTimeout(() => my === turn && start(sec), Math.min(0.6, ctx.outputLatency || ctx.baseLatency || 0) * 1000); }
    } catch { if (my !== turn) return; if (++bad >= 2) { bad = 0; return fail(); } if (!i) start(); setTimeout(() => { if (my === turn) done(); }, i ? 0 : 600 + text.length * 150); }
  };
  next();
}
