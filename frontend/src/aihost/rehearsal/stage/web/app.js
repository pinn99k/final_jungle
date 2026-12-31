// 화면. 녹화 보기와 직접 채팅이 같은 모양을 쓴다. 방송 그 자체는 core.js(고르기와 기억)와 live.js(시계)가 맡는다.
import { Live } from "./live.js";
import { shortNames } from "./prompts.js";
import { createPuppet } from "./host/puppet.js";
import { fromText, lipsAt } from "./host/lips.js";
import * as voice from "./sound.js";

const $ = (id) => document.getElementById(id), el = (tag, cls, text) => { const x = document.createElement(tag); if (cls) x.className = cls; if (text !== undefined) x.textContent = text; return x; };
const mm = (t) => `${Math.floor(t / 60)}:${String(Math.floor(t % 60)).padStart(2, "0")}`, won = (n) => `${n.toLocaleString("ko-KR")}원`;
const SET = { padding: "겨울 패딩", kitchen: "부엌 용품" };
const store = { get(k) { try { return JSON.parse(localStorage.getItem(`host.${k}`)); } catch { return null; } }, set(k, v) { try { localStorage.setItem(`host.${k}`, JSON.stringify(v)); } catch { /* 저장을 막은 브라우저에서는 이번 방송만 기억한다 */ } } };

const S = { set: "padding", mode: "rec", data: {}, live: null, rec: { t: 0, on: false, last: 0, i: -1 }, sample: null, sound: false, shown: new Set(), chatKey: "", model: "haiku" };
const data = () => S.data[S.set];

// ── 진행자 그림 ───────────────────────────────────────────
const talk = { line: null, lips: null, from: 0, noticed: 0 };
const MOOD = { 편안: "relaxed", 웃음: "happy", 신남: "happy", 진지: "neutral", 미안: "sad" }, HAND = { 인사: "greet", 상품: "show", 수량: "show", 답: "nod", 안내: "show", 끝인사: "bow" };
async function stage() {
  const box = $("host"), canvas = document.createElement("canvas"); let puppet = null;
  try { puppet = await createPuppet(canvas); } catch { /* 아래에서 멈춘 그림을 보여 준다 */ }
  if (!puppet) return;
  $("still").hidden = true; box.append(canvas);
  new ResizeObserver(() => { const k = Math.min(devicePixelRatio || 1, 2); canvas.width = Math.max(1, Math.round(box.clientWidth * k)); canvas.height = Math.max(1, Math.round(box.clientHeight * k)); }).observe(box);
  const calm = matchMedia("(prefers-reduced-motion: reduce)"); let before = 0;
  const draw = (now) => {
    requestAnimationFrame(draw); if (calm.matches && now - before < 400) return;
    const dt = before ? (now - before) / 1000 : 1 / 60; before = now;
    const since = talk.line ? (now - talk.from) / 1000 : 0, speaking = Boolean(talk.line) && since < talk.lips.seconds;
    puppet.draw({ dt, since, speaking, ...(speaking ? lipsAt(talk.lips, since) : { level: 0, wide: 0 }), emotion: MOOD[talk.line?.face] ?? "relaxed", gesture: speaking ? talk.first ? HAND[talk.line.kind] ?? "idle" : "idle" : "idle", ...(talk.rest && !speaking ? resting(now) : {}), noticed: talk.noticed ? (now - talk.noticed) / 1000 : -1 });
  };
  requestAnimationFrame(draw);
}
/** 쉬는 동안의 몸짓. 엔진이 이름을 주면 지금 있는 인형의 동작으로 바꾼다. */
const POSE = { 끄덕임: { gesture: "nod", emotion: "relaxed" }, 웃음: { gesture: "idle", emotion: "happy" }, "상품 보기": { gesture: "show", emotion: "relaxed" }, "채팅 읽기": { gesture: "idle", emotion: "neutral" }, 생각하기: { gesture: "idle", emotion: "relaxed" } };
const resting = (now) => ({ ...POSE[talk.rest.pose], since: (now - talk.rest.at) / 1000 });
function rest(r) {
  talk.rest = { pose: r.pose, at: performance.now() }; talk.ids = []; if (r.pose === "채팅 읽기") talk.noticed = performance.now();
  $("why").textContent = `잠깐 쉬는 중: ${r.pose}`; render();
}
function mouth(line) {
  talk.rest = null;
  talk.first = talk.line?.why !== line.why || talk.line?.kind !== line.kind; talk.line = line; talk.from = performance.now(); talk.lips = fromText(line.text, Math.max(0.6, S.sound ? line.end - line.start : line.text.length / 6.4));
  $("caption").textContent = line.text; $("why").textContent = line.block ? `지금 풀고 있는 망설임: ${line.block}` : line.why ? `이 말을 고른 까닭: ${line.why}` : "";
}

// ── 지금까지 있었던 일을 한 모양으로 ───────────────────────
function view() {
  if (S.mode === "live" && S.live) {
    const l = S.live, s = l.show.s;
    return { t: l.t, end: l.show.end, product: s.product ?? l.show.first.name, stock: s.stock, chats: s.chats, posts: s.botPosts, topics: s.topics.map((x) => ({ ...x, open: !x.done })), notes: Object.entries(s.people).flatMap(([name, p]) => p.notes.map((note) => ({ name, note }))), past: Object.entries(s.people).filter(([n, p]) => p.past?.length && s.chats.some((c) => c.name === n)).map(([n]) => n), log: l.log, answered: (c) => c };
  }
  const d = data(), t = S.rec.t, r = d.show, line = r.lines[S.rec.i];
  const stock = Object.fromEntries(d.input.product.products.flatMap((p) => p.options.map((o) => [`${p.name}|${o.size ?? o.color ?? ""}`, o.stock])));
  for (const e of d.events) if (e.type === "stock" && e.t <= t) { const k = Object.keys(stock).filter((x) => x.startsWith(`${e.product}|`)); stock[e.size ? `${e.product}|${e.size}` : k[0]] = e.left; }
  const topics = r.topics.filter((x) => x.first + 2 <= t).map((x) => ({ ...x, said: x.said <= t ? x.said : undefined, wrote: x.wrote <= t ? x.wrote : undefined, chats: x.chats.filter((id) => r.chats.find((c) => c.id === id).t <= t) })).map((x) => ({ ...x, open: !(x.said || x.wrote) }));
  const by = new Map(topics.map((x) => [x.id, x]));
  return { t, end: 600, product: line?.product ?? d.input.product.products[0].name, stock, posts: r.posts.filter((x) => x.t <= t), topics, notes: r.notes.filter((x) => x.t <= t), past: Object.keys(d.input.regulars.users).filter((n) => r.chats.some((c) => c.name === n && c.t <= t)), log: d.events.filter((e) => e.t <= t && ["join", "order", "owner"].includes(e.type)),
    chats: r.chats.filter((c) => c.t <= t).map((c) => { const x = by.get(c.topic); return c.state === "가림" || c.state === "반응" ? c : { ...c, state: !x || x.open ? "새 글" : c.state, why: x && !x.open ? c.why : "" }; }) };
}

// ── 그리기 ────────────────────────────────────────────────
const MARK = { 답함: "답함", 묶음: "묶음", 넘김: "넘김", 반응: "", "새 글": "" };
function render() {
  const v = view(), P = data().input.product, p = P.products.find((x) => x.name === v.product) ?? P.products[0], nick = shortNames(P);
  $("clock").textContent = `${mm(v.t)} / ${mm(v.end)}`; $("bar").style.width = `${Math.min(100, (v.t / v.end) * 100)}%`;
  if ($("photo").dataset.id !== String(p.id)) { $("photo").dataset.id = p.id; $("photo").src = `art/${p.id}.webp`; $("photo").alt = p.name; $("pname").textContent = p.name; }
  const cost = S.mode === "live" && S.live ? S.live.show.price(p) : p.price; $("price").textContent = cost < p.price ? `${won(cost)} (원래 ${won(p.price)})` : won(p.price);
  const sizes = Object.entries(v.stock).filter(([k]) => k.startsWith(`${p.name}|`)).map(([k, n]) => [k.split("|")[1], n]), key = sizes.map((x) => x.join()).join("|") + S.mode + Boolean(S.live?.running && S.live.aired);
  if ($("sizes").dataset.key !== key) { $("sizes").dataset.key = key; $("sizes").replaceChildren(...sizes.map(([name, n]) => { const b = el("button", n === 0 ? "gone" : n <= 3 ? "low" : ""); b.type = "button"; b.disabled = n === 0 || S.mode !== "live" || !S.live?.running || !S.live.aired; b.append(el("b", "", sizes.length > 1 ? name : "구매"), el("span", "", n === 0 ? "다 나감" : n <= 3 ? `${n}개 남음` : "있음")); b.onclick = () => buy(p, sizes.length > 1 ? name : undefined, n); return b; })); }
  chat(v); answering(v); panel(v, nick);
  const live = S.live?.running; $("buyhint").textContent = S.mode === "live" ? (live ? "누르면 내가 주문한 것으로 들어가요. 진짜 결제는 없어요." : "") : "녹화에서는 살 수 없어요.";
}
/** 채팅창. 새로 생긴 것만 붙이고, 상태가 바뀐 줄만 고친다. */
function chat(v) {
  const box = $("log"), key = `${S.mode}${S.set}${S.run ?? 0}`; if (S.chatKey !== key) { S.chatKey = key; box.replaceChildren(); S.rows = new Map(); }
  const items = [...v.chats.map((c) => ({ id: c.id, t: c.t, kind: "chat", c })), ...v.posts.map((x, i) => ({ id: `p${i}`, t: x.t, kind: "post", x })), ...v.log.map((e, i) => ({ id: `e${i}`, t: e.t, kind: e.type, e }))].sort((a, b) => a.t - b.t);
  const ids = new Set(items.map((x) => x.id)); for (const [id, row] of S.rows) if (!ids.has(id)) { row.remove(); S.rows.delete(id); }
  const low = box.scrollHeight - box.scrollTop - box.clientHeight < 80; let added = false;
  for (const it of items) {
    let row = S.rows.get(it.id);
    if (!row) {
      row = el("li", it.kind); added = true;
      if (it.kind === "chat") row.append(el("b", "", it.c.name), el("p", "", it.c.text), el("small"));
      if (it.kind === "post") row.append(el("b", "", "관리봇"), el("p", "", `${it.x.to.map((n) => `@${n}`).join(" ")} ${it.x.text}`), el("small"));
      if (it.kind === "join") row.append(el("p", "", `${it.e.count}명이 들어왔어요`));
      if (it.kind === "order") row.append(el("p", "", `주문 1건: ${it.e.product}${it.e.size ? ` ${it.e.size}` : ""}`));
      if (it.kind === "owner") row.append(el("b", "", "사장님이 솔이에게"), el("p", "", it.e.text), el("small", "", "손님에게는 안 보여요"));
      S.rows.set(it.id, row); const later = [...box.children].find((x) => Number(x.dataset.t) > it.t); row.dataset.t = it.t; later ? later.before(row) : box.append(row);
      if (it.kind === "chat" && it.c.name === me()) row.classList.add("mine");
    }
    if (it.kind === "chat") {
      const c = it.c, mark = c.state === "가림" ? `관리봇이 가림: ${c.why}` : /글로/.test(c.why ?? "") ? "글로 답함" : c.state === "답함" ? "말로 답함" : c.state === "묶음" && /함께/.test(c.why ?? "") ? "묶어서 답함" : MARK[c.state] && c.state !== "묶음" ? MARK[c.state] : "";
      if (row.lastChild.textContent !== mark) row.lastChild.textContent = mark; row.classList.toggle("hidden", c.state === "가림");
    }
  }
  if (added && low) box.scrollTop = box.scrollHeight;
}
/** 솔이가 지금 답하는 글. 답의 첫 문장에만 글 번호가 있어서, 같은 답이 이어지는 동안 그대로 둔다. */
function answering(v) {
  const l = talk.line, on = l && (S.mode === "live" ? S.live?.running : S.rec.on), same = on && talk.ids && talk.block === `${l.topic}|${l.askedAt}`;
  if (l && l !== talk.seen) { talk.seen = l; const ids = l.replyTo?.length ? l.replyTo : l.looking ?? []; if (ids.length || !same) { talk.ids = l.about === "돌봄" ? [] : ids; talk.block = l.topic ? `${l.topic}|${l.askedAt}` : null; } talk.look = Boolean(l.looking); }
  const list = on ? (talk.ids ?? []).map((id) => v.chats.find((c) => c.id === id)).filter((c) => c && c.state !== "가림") : [], key = list.map((c) => c.id).join() + talk.look;
  for (const [id, row] of S.rows) row.classList.toggle("now", list.some((c) => c.id === id));
  if ($("now").dataset.key === key) return; $("now").dataset.key = key; $("now").hidden = !list.length; if (!list.length) return;
  $("now").replaceChildren(el("small", "", talk.look ? "솔이가 보고 있는 채팅" : list.length > 1 ? `솔이가 ${list.length}개를 묶어서 답하는 중` : "솔이가 답하는 중"), ...list.slice(0, 3).map((c) => { const p = el("p"); p.append(el("b", "", c.name), ` ${c.text}`); return p; }), ...(list.length > 3 ? [el("p", "", `그리고 ${list.length - 3}개 더`)] : []));
}
function panel(v, nick) {
  const asks = v.topics.filter((x) => ["질문", "고민", "살래요", "속마음"].includes(x.kind)), wait = asks.filter((x) => x.open), done = asks.filter((x) => !x.open).sort((a, b) => (b.said ?? b.wrote ?? 0) - (a.said ?? a.wrote ?? 0));
  const n = (x) => new Set(x.chats.map((id) => v.chats.find((c) => c.id === id)?.name)).size;
  const row = (x) => { const r = el("li", x.open ? "wait" : ""); r.append(el("b", "", `${n(x)}명`), el("p", "", x.label), el("small", "", x.open ? "기다림" : x.said ? "말로 답함" : x.wrote ? "글로 답함" : "주문해서 풀림")); return r; };
  const fill = (id, list, empty) => { const key = list.map((x) => x.textContent).join("|"); if ($(id).dataset.key === key) return; $(id).dataset.key = key; $(id).replaceChildren(...(list.length ? list : [el("li", "none", empty)])); };
  fill("waits", wait.sort((a, b) => n(b) - n(a)).slice(0, 6).map(row), "기다리는 물음이 없어요"); fill("dones", done.slice(0, 7).map(row), "아직 없어요");
  const hid = v.chats.filter((c) => c.state === "가림"), why = {}; for (const c of hid) why[c.why] = (why[c.why] ?? 0) + 1;
  fill("hides", Object.entries(why).map(([k, x]) => { const r = el("li"); r.append(el("b", "", `${x}개`), el("p", "", k)); return r; }), "가린 글이 없어요");
  fill("notes", [...v.past.map((x) => ({ name: x, note: "전에 온 손님" })), ...v.notes].map((x) => { const r = el("li"); r.append(el("b", "", x.name), el("p", "", x.note)); return r; }), "아직 적은 것이 없어요");
  const l = S.live; $("count").textContent = S.mode === "live" && l ? `Claude를 ${l.count.host + l.count.bot}번 불렀어요. 답까지 솔이 ${l.took.host.toFixed(1)}초, 관리봇 ${l.took.bot.toFixed(1)}초.` : `이 녹화는 Claude를 ${data().show.calls.host + data().show.calls.bot}번 불러 만들었어요.`;
}

// ── 녹화 ──────────────────────────────────────────────────
function seek(t) { const r = S.rec; r.t = Math.max(0, Math.min(600, t)); const L = data().show.lines; r.i = L.findLastIndex((x) => x.start <= r.t); if (r.i >= 0) mouth(L[r.i]); render(); }
function recTick() {
  const r = S.rec; if (!r.on) return; const now = performance.now(), L = data().show.lines, cur = L[r.i]; let t = r.t + Math.min(1, (now - r.last) / 1000); r.last = now;
  if (r.reading && cur) t = Math.min(t, cur.end - 0.01); // 소리가 끝날 때까지 다음 문장으로 넘어가지 않는다
  const before = r.t; r.t = t;
  if (data().events.some((e) => e.type === "chat" && e.t > before && e.t <= t)) talk.noticed = now;
  while (L[r.i + 1] && L[r.i + 1].start <= r.t) {
    r.i++; if (!S.sound) { mouth(L[r.i]); continue; }
    r.reading = true; const i = r.i, next = () => { if (r.i === i) { r.reading = false; r.t = Math.max(r.t, L[i].end); } };
    voice.play(L[i].text, (sec) => mouth(sec ? { ...L[i], end: L[i].start + sec } : L[i]), next, () => { next(); mute(); }); voice.ready(L.slice(i + 1, i + 4).map((l) => l.text)); break;
  }
  render(); if (r.t >= 598) { r.on = false; buttons(); report(data().show.briefing, null); }
}
setInterval(recTick, 150);

// ── 소리 ──────────────────────────────────────────────────
function sound(on) {
  S.sound = on; $("sound").setAttribute("aria-pressed", on); $("sound").textContent = on ? "소리 끄기" : "소리 켜기";
  if (!on) { voice.stop(); S.rec.reading = false; } S.live?.setVoice(on ? voice : null);
}
const mute = () => { sound(false); say("소리를 낼 수 없어 자막으로 이어 갑니다."); };
async function loud() { try { await voice.open(); if (!S.sound) sound(true); } catch { mute(); } }
$("voice").append(...Object.entries(voice.VOICES).map(([k, v]) => new Option(v, k))); $("voice").value = store.get("voice") ?? "F1"; voice.choose($("voice").value);
$("voice").onchange = async (e) => { voice.choose(e.target.value); store.set("voice", e.target.value); if (S.live?.running || S.rec.on) return; try { await voice.open(); voice.play("안녕하세요, 솔이예요. 이 목소리 어때요?", () => {}, () => {}, mute); } catch { mute(); } };

// ── 직접 채팅 ─────────────────────────────────────────────
const me = () => $("nick").value.trim() || "나";
const say = (text) => { $("notice").textContent = text; $("notice").hidden = !text; };
const WHY = { not_granted: "Ollama 상한에 닿았거나 키를 못 읽어서 멈췄어요.", sampling_disabled: "이 계정에서는 페이지가 Claude를 부를 수 없어요. 녹화를 봐 주세요.", rate_limited: "Claude 사용량이 잠깐 막혔어요." };
async function ai(role, prompt, signal) {
  const r = await S.sample(`${S.live.fixed[role]}\n\n${"─".repeat(20)}\n아래가 지금 방송에서 온 물음이다. 위의 지시대로 JSON 하나만 답한다.\n\n${prompt}`, { cache: false, effort: "low", signal, model: role });
  return r.text;
}
async function start() {
  // 방송을 시작하면 소리도 켠다. 한 번 끈 사람에게는 켜지 않는다.
  const mouthful = S.sound ? loud() : null; // 목소리를 켜는 동안 첫 이야기도 함께 부탁한다
  if (!S.sample) S.sample = await Promise.race([claude_use("sample"), new Promise((r) => setTimeout(() => r(null), 8000))]);
  if (!S.sample) return say("여기서는 Claude를 부를 수 없어요. claude.ai에 로그인한 화면에서 열어 주세요. 녹화는 볼 수 있어요.");
  say(""); S.rec.on = false; S.rec.reading = false; voice.stop(); $("report").hidden = true;
  const d = data(), kept = store.get(`people.${S.set}`), input = { ...d.input, regulars: kept ? { users: { ...d.input.regulars.users, ...kept } } : d.input.regulars };
  const crowd = $("crowd").checked ? squeeze(d.events.filter((e) => e.type !== "owner"), Number($("minutes").value)) : [];
  S.mode = "live"; S.run = (S.run ?? 0) + 1; talk.line = null; talk.rest = null; $("caption").textContent = ""; $("why").textContent = "";
  const l = (S.live = new Live(input, { minutes: Number($("minutes").value), crowd }, ai, {
    line: mouth, rest, idle: () => { if (S.live?.show.s.asking && S.live.show.s.draft?.beat?.topic) rest({ pose: "채팅 읽기" }); }, air: () => { buttons(); render(); $("say").focus({ preventScroll: true }); }, change: () => { render(); }, end: () => finish(),
    error: (code, on) => { if (code === "voice") mute(); else say(`${WHY[code] ?? "Claude의 답을 받지 못했어요."} ${on ? "솔이는 준비해 둔 말로 이어 가요." : code === "not_granted" || code === "sampling_disabled" ? "" : "방송을 멈췄어요. 조금 뒤에 '이어서 보기'를 눌러 주세요."}`.trim()); buttons(); },
    calm: () => say(""),
  }));
  l.log = []; const push = l.show.push.bind(l.show); l.show.push = (e) => { if (["join", "order", "owner"].includes(e.type)) l.log.push(e); if (e.type === "chat") talk.noticed = performance.now(); return push(e); };
  l.play(mouthful ? voice : null); buttons(); render();
}
/** 짧은 방송이면 지어낸 손님들의 채팅도 그만큼 줄여 당긴다. */
function squeeze(events, minutes) { const k = minutes / 10; if (k >= 1) return events.map((e) => ({ ...e })); let i = 0; return events.filter((e) => e.type !== "chat" || i++ % Math.round(1 / k) === 0).map((e) => ({ ...e, t: e.t * k })); }
const claude_use = async (name) => { try { return (await window.claude?.use?.(name)) ?? null; } catch { return null; } };
function finish() {
  const s = S.live.show, m = s.memory(), users = {};
  fetch("/keep", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ run: S.run, set: S.set, lines: s.s.lines, rests: s.s.rests, blocks: s.s.blocks, chats: s.s.chats, orders: s.s.orders, briefing: s.briefing() }) }).catch(() => {}); for (const [n, x] of Object.entries(m)) if (x.past.length) users[n] = x.past.slice(-4);
  store.set(`people.${S.set}`, { ...(store.get(`people.${S.set}`) ?? {}), ...users }); buttons(); render(); report(s.briefing(), m); say("방송이 끝났어요. 아래에 브리핑이 있어요.");
}
function report(text, people) {
  $("report").hidden = false; const out = []; let list = null;
  for (const l of text.split("\n")) { if (l.startsWith("## ")) { out.push(el("h3", "", l.slice(3))); list = el("ul"); out.push(list); } else if (l.startsWith("- ") && list) list.append(el("li", "", l.slice(2))); }
  $("brief").replaceChildren(...out); const names = Object.entries(people ?? {}).filter(([, x]) => x.notes.length || x.past.length);
  $("again").hidden = S.mode !== "live"; $("remember").textContent = names.length ? `다음 방송에서 알아볼 손님: ${names.map(([n]) => n).join(", ")}` : "";
}
function buy(p, size, left) { const l = S.live; if (!l?.running) return; l.push({ type: "order", product: p.name, size, name: me() }); l.push({ type: "stock", product: p.name, size, left: left - 1 }); }

const RUSH = { padding: ["구스 덕 뭐가 더 따뜻해요?", "사이즈 크게 나왔나요", "모자 떼지나요", "세탁기 돼요?", "ㅋㅋㅋㅋ", "가격이요", "구스랑 덕다운 차이가 뭐예요", "평소 M인데 뭐 사요", "반품 돼요?", "개비싸 ㅅㅂ", "얼마예요", "무료배송 최저가 www.cheap-padding.example", "내일 받을 수 있어요?", "세탁기 돌려도 되나"], kitchen: ["인덕션 돼요?", "이거 무거워요?", "식세기 되나요", "가격이요", "ㅋㅋㅋㅋ", "인덕션에서도 되나", "몇 인용이에요", "얼마예요", "반품 돼요?", "코팅 금방 벗겨져요?", "광고) 최저가 주방 www.kitchen.example", "뚜껑 있어요?", "후라이팬은 얼마", "우리집 인덕션인데 ㄱㅊ?"] };
const NAMES = ["모과", "서리태", "감자탕", "하마터면", "두부집사", "라떼한잔", "뽀글이", "수달", "산책러", "귤까먹기", "꾸벅꾸벅", "조용한손님", "오리날다", "텅장주인"];
const now = () => { const l = S.live, P = data().input.product.products.find((x) => x.name === l.show.s.product); return { l, P, sizes: Object.entries(l.show.s.stock).filter(([a]) => a.startsWith(`${P.name}|`)).map(([a, n]) => ({ size: P.options[0].size ? a.split("|")[1] : undefined, left: n })) }; };
const DO = {
  flood() { const { l, P, sizes } = now(), z = sizes.filter((x) => x.left > 0); [0, 1, 2, 3, 4].forEach((i) => setTimeout(() => { const x = z[i % z.length]; if (!l.running || !x || x.left < 1) return; x.left--; l.push({ type: "order", product: P.name, size: x.size, name: NAMES[i + 5] }); l.push({ type: "stock", product: P.name, size: x.size, left: x.left }); }, i * 900)); },
  gone() { const { l, P, sizes } = now(); for (const x of sizes) if (x.left > 0) l.push({ type: "stock", product: P.name, size: x.size, left: 0 }); },
  come() { S.live.push({ type: "join", count: 20 }); },
  sale() { const l = S.live, P = data().input.product.products.find((x) => x.name === l.show.s.product); l.push({ type: "sale", product: P.name, price: Math.round((P.price * 0.85) / 1000) * 1000, sec: 60 }); },
  rush() { RUSH[S.set].forEach((text, i) => setTimeout(() => S.live?.running && S.live.push({ type: "chat", name: NAMES[i], text }), i * 550)); },
  order() { const l = S.live, P = data().input.product.products.find((x) => x.name === l.show.s.product), k = Object.entries(l.show.s.stock).filter(([a, n]) => a.startsWith(`${P.name}|`) && n > 0); [0, 1].forEach((i) => { const [a, n] = k[i % k.length] ?? []; if (!a) return; const size = P.options[0].size ? a.split("|")[1] : undefined; setTimeout(() => { if (!l.running) return; l.push({ type: "order", product: P.name, size, name: NAMES[i + 3] }); l.push({ type: "stock", product: P.name, size, left: Math.max(0, l.show.s.stock[a] - 1) }); }, i * 1500); }); },
  last() { const l = S.live, P = data().input.product.products.find((x) => x.name === l.show.s.product), k = Object.entries(l.show.s.stock).find(([a, n]) => a.startsWith(`${P.name}|`) && n > 1); if (k) l.push({ type: "stock", product: P.name, size: P.options[0].size ? k[0].split("|")[1] : undefined, left: 1 }); },
};

// ── 누르는 것 ─────────────────────────────────────────────
function buttons() {
  const live = S.mode === "live", l = S.live, on = live ? l?.running : S.rec.on, over = live && l?.over, prep = live && l && !l.aired;
  document.body.dataset.mode = S.mode; document.body.toggleAttribute("data-prep", Boolean(prep)); $("prep").hidden = !(prep && on); $("clock").hidden = Boolean(prep); $("cover").hidden = on || (live && !over && l) || false;
  $("state").textContent = live ? (over ? "방송 끝" : !on ? "잠깐 멈춤" : prep ? "준비 중" : "방송 중") : "녹화"; $("state").classList.toggle("on", Boolean(live && on && !prep));
  $("pause").textContent = on ? "잠깐 멈춤" : "이어서 보기"; $("pause").hidden = over || (!live && !S.rec.on) || Boolean(prep && on); $("stop").textContent = prep ? "그만두기" : "방송 끝내기"; $("stop").hidden = !live || over; $("jump").hidden = live;
  for (const x of document.querySelectorAll("#say, #send, #acts button, #owner, #ownergo")) x.disabled = !(live && on && !prep);
  $("say").placeholder = live && on && !prep ? "채팅을 쳐 보세요" : "방송을 시작하면 채팅을 칠 수 있어요"; $("recplay").textContent = S.rec.t > 1 && S.rec.t < 590 ? "녹화 이어서 보기" : "녹화 보기";
}
async function load(set) {
  S.set = set; if (!S.data[set]) S.data[set] = await (await fetch(`data/${set}.json`)).json();
  S.live?.pause(); S.live?.stop?.abort(); S.live = null; S.mode = "rec"; S.rec.on = false; voice.stop(); $("report").hidden = true; $("photo").dataset.id = ""; seek(set === "padding" ? 268 : 250); buttons();
}
$("go").onclick = $("again").onclick = start;
$("recplay").onclick = () => { if (S.mode === "live") { S.live?.pause(); S.live = null; S.mode = "rec"; seek(0); } if (S.rec.t > 590) seek(0); S.rec.on = true; S.rec.last = performance.now(); $("report").hidden = true; buttons(); render(); };
$("pause").onclick = () => { if (S.mode === "live") S.live.running ? S.live.pause() : (say(""), S.live.play(S.sound ? voice : null)); else { S.rec.on = !S.rec.on; S.rec.last = performance.now(); if (!S.rec.on) { voice.stop(); S.rec.reading = false; } } buttons(); };
$("stop").onclick = () => { if (!S.live.aired) return load(S.set); S.live.finish(); $("stop").disabled = true; setTimeout(() => ($("stop").disabled = false), 4000); say("솔이가 끝인사를 준비해요."); setTimeout(() => say(""), 6000); };
$("jump").onclick = () => seek(0);
$("sound").onclick = () => { S.muted = S.sound; S.sound ? sound(false) : loud(); };
$("chatform").onsubmit = (e) => { e.preventDefault(); const x = $("say"), text = x.value.trim(); if (!text || !S.live?.running) return; S.live.push({ type: "chat", name: me(), text }); x.value = ""; $("log").scrollTop = $("log").scrollHeight; };
$("ownerform").onsubmit = (e) => { e.preventDefault(); const x = $("owner"), text = x.value.trim(); if (!text || !S.live?.running) return; S.live.push({ type: "owner", text }); x.value = ""; };
$("acts").onclick = (e) => DO[e.target.closest("button")?.dataset.do]?.();
$("model").onchange = (e) => { S.model = e.target.value; };
$("forget").onclick = () => { store.set(`people.${S.set}`, null); $("remember").textContent = "이 브라우저에 적어 둔 손님 기억을 지웠어요."; };
for (const b of document.querySelectorAll("#sets button")) b.onclick = () => { for (const x of document.querySelectorAll("#sets button")) x.setAttribute("aria-pressed", x === b); load(b.dataset.set); };
// 화면을 벗어나면 하던 문장까지만 말하고 조용히 멈췄다가, 돌아오면 저절로 이어 간다. 직접 멈춘 방송은 건드리지 않는다.
document.addEventListener("visibilitychange", () => { const l = S.live; if (document.hidden) { if (l?.running) { S.away = l; l.leave(); } } else if (S.away) { if (S.away === l && !l.over) { l.play(l.voice); buttons(); } S.away = null; } });

window.__host = S; // 시험할 때 상태를 보려고 둔다
stage(); load("padding");
