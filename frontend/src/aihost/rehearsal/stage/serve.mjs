// 솔이 방송 시험장을 이 컴퓨터에서만 켠다: node serve.mjs   그다음 http://localhost:5210
// AI는 이 컴퓨터에 로그인된 Claude로 부른다. 소넷이 말하고 하이쿠가 채팅을 정리한다.
import fs from "node:fs";
import { spawn } from "node:child_process";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const HERE = path.dirname(fileURLToPath(import.meta.url)), WEB = path.join(HERE, "web"), PORT = Number(process.env.PORT ?? 5210);
process.env.AI_HOST_RECORDS ??= path.join(HERE, "..", "runs");
const { ask, close } = await import("./engine/ask.mjs");
const RUN = process.env.RUN ?? "c6", RUNS = path.join(HERE, "..", "runs");
const TYPE = { ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8", ".webp": "image/webp", ".json": "application/json; charset=utf-8" };
const MODELS = { host: process.env.HOST_MODEL ?? "kimi-k3.1-pro", bot: "gemma4:31b" };
const LOG = path.join(HERE, "..", "live", new Date().toISOString().slice(0, 16).replace(/\D/g, ""));
const J = (f, z) => (fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, "utf8")) : z);
const pick = (x, ks) => Object.fromEntries(ks.map((k) => [k, x[k]]));

/** 페이지가 읽을 자료: 상품과 지어낸 손님, 그리고 마지막 회차의 녹화. */
function data(set) {
  const S = path.join(HERE, "engine", set), R = path.join(RUNS, `${RUN}-${set}`);
  const rows = fs.readFileSync(path.join(R, "calls.jsonl"), "utf8").split("\n").filter(Boolean).map(JSON.parse), st = rows.at(-1).state, notes = [];
  for (const r of rows) if (r.who === "bot") try { for (const n of JSON.parse(r.text.slice(r.text.indexOf("{"), r.text.lastIndexOf("}") + 1)).notes ?? []) notes.push({ t: r.t, ...n }); } catch { /* 못 읽는 답은 건너뛴다 */ }
  return {
    input: { product: J(path.join(S, "product.json")), stories: J(path.join(S, "stories.json")), talk: J(path.join(S, "talk.json"), { items: [] }), regulars: J(path.join(S, "regulars.json"), { users: {} }) },
    events: J(path.join(S, "events-4.json")),
    show: {
      lines: J(path.join(R, "lines.json"), st.lines).map((l) => pick(l, ["start", "end", "text", "kind", "why", "face", "product", "replyTo", "topic", "about", "askedAt"])),
      chats: J(path.join(R, "chats.json"), st.chats).map((c) => pick(c, ["id", "t", "name", "text", "state", "why", "topic"])),
      topics: st.topics.map((t) => pick(t, ["id", "label", "kind", "first", "said", "wrote", "chats"])),
      posts: st.botPosts, notes, calls: st.calls, briefing: fs.existsSync(path.join(R, "briefing.md")) ? fs.readFileSync(path.join(R, "briefing.md"), "utf8") : "",
    },
  };
}
// ── 목소리: Supertonic 3을 이 컴퓨터에서 돌린다. 처음 쓸 때 켜고, 10분 안 쓰면 끈다. ──
const VOICE = process.env.AI_HOST_VOICE ?? "D:/House/ai-host-voice", VPORT = PORT + 2;
let mouth = null, rest = null;
function wake() {
  clearTimeout(rest); rest = setTimeout(() => mouth?.p.stdin.end(), 600000); rest.unref();
  if (mouth) return mouth.up;
  const p = spawn(path.join(VOICE, "venv/Scripts/python.exe"), ["-X", "utf8", path.join(HERE, "voice.py"), String(VPORT), path.join(VOICE, "model")], { env: { ...process.env, HF_HUB_OFFLINE: "1" }, stdio: ["pipe", "pipe", "inherit"], windowsHide: true });
  try { os.setPriority(p.pid, os.constants.priority.PRIORITY_ABOVE_NORMAL); } catch { /* 못 올리면 그대로 둔다 */ }
  const up = new Promise((ok, no) => { p.stdout.on("data", (d) => { if (String(d).includes("준비됨")) ok(); if (process.env.VOICE_LOG) fs.appendFileSync(process.env.VOICE_LOG, d); }); p.on("error", no); p.on("close", () => { if (mouth?.p === p) mouth = null; no(new Error("목소리가 꺼짐")); }); });
  up.catch(() => {}); mouth = { p, up }; return up;
}
async function speak(text, voice, now) {
  await wake(); const a = await fetch(`http://127.0.0.1:${VPORT}/`, { method: "POST", body: JSON.stringify({ text, voice, now }), signal: AbortSignal.timeout(15000) });
  if (!a.ok) throw new Error(`목소리 ${a.status}`); return Buffer.from(await a.arrayBuffer());
}
const body = async (q) => { let s = ""; for await (const c of q) { s += c; if (s.length > 4e6) throw new Error("너무 긴 글"); } return JSON.parse(s); };

http.createServer(async (q, r) => {
  const send = (code, type, x) => { r.writeHead(code, { "Content-Type": type, "Cache-Control": "no-store" }); r.end(x); };
  const own = [`localhost:${PORT}`, `127.0.0.1:${PORT}`];
  // 다른 웹사이트가 이 컴퓨터의 Claude를 부르지 못하게 이 페이지에서 온 것만 받는다.
  if (!own.includes(q.headers.host)) return send(403, "text/plain", "");
  try {
    const u = decodeURIComponent(new URL(q.url, "http://x").pathname);
    if (q.method === "POST") {
      if (!own.some((h) => q.headers.origin === `http://${h}`) || q.headers["content-type"] !== "application/json") return send(403, "text/plain", "");
      const b = await body(q);
      if (u === "/voice") return send(200, "audio/wav", await speak(String(b.text), String(b.voice), b.now === true));
      fs.mkdirSync(LOG, { recursive: true });
      if (u === "/ask" && Object.hasOwn(MODELS, b.model)) {
        const stop = new AbortController(); r.on("close", () => { if (!r.writableEnded) stop.abort(); }); // 페이지가 물리면 부르던 Claude를 끈다
        const a = await ask({ via: "ollama", model: MODELS[b.model], fixed: b.fixed, prompt: b.prompt, tag: `stage:${b.model}`, signal: stop.signal, fresh: true, tries: 2 });
        fs.appendFileSync(path.join(LOG, "calls.jsonl"), JSON.stringify({ at: new Date().toISOString(), run: b.run, model: MODELS[b.model], usd: a.usd, ms: a.ms, prompt: b.prompt, text: a.text }) + "\n");
        return send(200, TYPE[".json"], JSON.stringify({ text: a.text }));
      }
      if (u === "/keep") { fs.writeFileSync(path.join(LOG, `방송-${new Date().toTimeString().slice(0, 8).replace(/:/g, "")}.json`), JSON.stringify(b, null, 1)); return send(200, TYPE[".json"], "{}"); }
      return send(404, "text/plain", "");
    }
    const m = u.match(/^\/data\/(padding|kitchen)\.json$/);
    if (m) return send(200, TYPE[".json"], JSON.stringify(data(m[1])));
    const f = path.join(WEB, u === "/" ? "index.html" : u);
    if (!f.startsWith(WEB + path.sep) || !fs.existsSync(f) || !fs.statSync(f).isFile()) return send(404, "text/plain", "");
    send(200, TYPE[path.extname(f)] ?? "application/octet-stream", fs.readFileSync(f));
  } catch (e) { console.error(new Date().toISOString(), e.message); send(500, TYPE[".json"], JSON.stringify({ code: ["not_granted", "rate_limited"].includes(e.code) ? e.code : "failed" })); }
}).listen(PORT, "127.0.0.1", () => console.log(`http://localhost:${PORT} 켜짐, 기록 ${LOG}`));
for (const x of ["SIGINT", "SIGTERM"]) process.on(x, () => { close(); mouth?.p.kill(); process.exit(); });
