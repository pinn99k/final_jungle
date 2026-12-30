// AI에게 묻는 길을 하나로 모은다. 같은 물음의 답은 녹화해 두고 다시 쓴다.
//   claude: 이 컴퓨터에 로그인된 Claude Code를 부른다
//   ollama: 이번 부름까지 더해 AI_HOST_PAY에 적은 달러를 넘을 수 있으면 부르지 않고 멈춘다
import { execSync, spawn } from "node:child_process";
import { createHash } from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";

/** 녹화는 레포에 올라가지 않게 레포 밖에 둔다. */
export const HOME =
  process.env.AI_HOST_RECORDS ?? path.join(os.homedir(), ".ai-host");
const SAVED = path.join(HOME, "saved"),
  LEDGER = path.join(HOME, "ledger.jsonl");
fs.mkdirSync(SAVED, { recursive: true });

// 백만 토큰에 $: 넣기, 저장된 넣기, 받기 (2026-12-30 ollama.com/pricing)
export const PRICE = {
  "gemma4:31b": [0.14, 0.05, 0.4],
  "kimi-k3.1-pro": [2, 0.2, 10],
};
const LONGEST = 1200, // 답 하나의 길이 상한(토큰)
  ATONCE = 3; // 한꺼번에 부를 수 있는 수 (2026-12-30 ollama.com/pricing)
/** 이 실행에서 부른 것을 장부에서 골라내는 표. */
export const RUN = `${Date.now().toString(36)}-${process.pid}`;

/** 시험할 때만 이 컴퓨터의 가짜 서버로 돌린다. 키가 다른 곳으로 새지 않게 다른 주소는 받지 않는다. */
const FAKE = process.env.AI_HOST_FAKE;
if (FAKE && !/^http:\/\/127\.0\.0\.1:\d+$/.test(FAKE))
  throw new Error("AI_HOST_FAKE에는 http://127.0.0.1:번호만 쓸 수 있다");
const SERVER = FAKE || "https://ollama.com";

export const parse = (text) => {
  try {
    return JSON.parse(text.slice(text.indexOf("{"), text.lastIndexOf("}") + 1));
  } catch {
    return null;
  }
};
export const ledger = () =>
  fs.existsSync(LEDGER)
    ? fs
        .readFileSync(LEDGER, "utf8")
        .split("\n")
        .filter(Boolean)
        .map(JSON.parse)
    : [];
const sum = (key) =>
  ledger().reduce((n, x) => n + (x.via === "ollama" ? (x[key] ?? 0) : 0), 0);
export const paid = () => sum("usd");
/** 물리거나 끊겨서 값을 못 받은 부름에, 많아야 이만큼 나갔을 수 있다. */
export const maybe = () => sum("maybe");
export const cap = () => Number(process.env.AI_HOST_PAY ?? 0) || 0;
const write = (x) =>
  fs.appendFileSync(
    LEDGER,
    JSON.stringify({ at: new Date().toISOString(), run: RUN, ...x }) + "\n",
  );

// 윈도우의 Claude Code는 Git Bash가 있어야 켜진다. 못 찾는 자리에 깔렸으면 git에게 물어서 알려 준다.
if (process.platform === "win32" && !process.env.CLAUDE_CODE_GIT_BASH_PATH) {
  const root = execSync("git --exec-path")
    .toString()
    .trim()
    .split(/[\\/]mingw64/)[0];
  process.env.CLAUDE_CODE_GIT_BASH_PATH = path.win32.join(
    root,
    "bin",
    "bash.exe",
  );
}

/** 켜는 데 2~3초 걸려서 다음 물음에 쓸 것을 하나씩 미리 켜 둔다. */
const warm = new Map();
function start(model, fixed) {
  const file = path.join(
    os.tmpdir(),
    `aihost-${key(model, fixed, "").slice(0, 16)}.md`,
  );
  fs.writeFileSync(file, fixed);
  const p = spawn(
    "claude",
    // prettier-ignore
    ["-p", "--model", model, "--effort", "low", "--system-prompt-file", `"${file}"`, "--tools", '""', "--setting-sources", '""',
      "--strict-mcp-config", "--no-session-persistence", "--input-format", "stream-json",
      "--output-format", "stream-json", "--verbose"],
    {
      shell: true,
      cwd: os.tmpdir(),
      stdio: ["pipe", "pipe", "pipe"],
      windowsHide: true,
    },
  );
  try {
    // 켜지는 동안 컴퓨터를 많이 써서, 목소리를 만드는 일에 밀리게 둔다.
    os.setPriority(p.pid, os.constants.priority.PRIORITY_BELOW_NORMAL);
  } catch {
    /* 못 낮추면 그대로 둔다 */
  }
  let out = "",
    err = "";
  p.stdout.on("data", (d) => (out += d));
  p.stderr.on("data", (d) => (err += d));
  const done = new Promise((ok) => p.on("close", () => ok({ out, err })));
  return { p, done };
}
/** 윈도우에서는 명령 창만 꺼지고 Claude가 남으니 딸린 것까지 끈다. */
function kill(p) {
  if (process.platform === "win32")
    spawn("taskkill", ["/pid", String(p.pid), "/T", "/F"], {
      windowsHide: true,
      stdio: "ignore",
    });
  else p.kill();
}
async function claude(model, fixed, prompt, more, signal) {
  const id = model + fixed;
  const now = warm.get(id) ?? start(model, fixed);
  warm.delete(id);
  if (more) warm.set(id, start(model, fixed));
  const from = performance.now();
  now.p.stdin.end(
    JSON.stringify({
      type: "user",
      message: { role: "user", content: prompt },
    }) + "\n",
  );
  const stop = () => kill(now.p),
    late = setTimeout(stop, 90000);
  signal?.addEventListener("abort", stop);
  const { out, err } = await now.done;
  clearTimeout(late);
  signal?.removeEventListener("abort", stop);
  if (signal?.aborted) throw new Error("물린 물음");
  const r = out
    .split("\n")
    .filter(Boolean)
    .map((l) => {
      try {
        return JSON.parse(l);
      } catch {
        return {};
      }
    })
    .find((x) => x.type === "result");
  if (!r || r.is_error)
    throw new Error(`claude: ${(r?.result ?? err ?? "").slice(0, 300)}`);
  const u = r.usage;
  return {
    text: r.result,
    ms: Math.round(performance.now() - from),
    usd: r.total_cost_usd,
    inn:
      u.input_tokens +
      u.cache_read_input_tokens +
      u.cache_creation_input_tokens,
    hit: u.cache_read_input_tokens,
    out: u.output_tokens,
  };
}
/** code는 live.js가 읽는다. not_granted면 다시 부르지 않고 방송을 멈춘다. */
export const fault = (message, code) =>
  Object.assign(new Error(message), { code });

let open = 0, // 지금 부르고 있는 수
  held = 0; // 그 부름들에 많아야 나갈 돈
const line = [];
/** 자리가 날 때까지 기다린다. 기다리다 물리면 부르지 않는다. */
async function seat(signal) {
  while (open >= ATONCE && !signal?.aborted)
    await new Promise((ok) => {
      line.push(ok);
      signal?.addEventListener("abort", ok, { once: true });
    });
  if (signal?.aborted) throw new Error("물린 물음");
  open++;
}
/** 글자 하나가 토큰 몇 개인지. 처음에는 넉넉히 1로 보고, 답이 오면 잰 값으로 바꾼다. */
const dense = new Map();
function most(model, chars) {
  const [a, , c] = PRICE[model];
  return (chars * (dense.get(model) ?? 1) * a + LONGEST * c) / 1e6;
}
/** 서버에 닿지도 못해 돈이 나갔을 리 없는 실패. */
const UNSENT =
  /ECONNREFUSED|ENOTFOUND|EAI_AGAIN|ENETUNREACH|EHOSTUNREACH|CONNECT_TIMEOUT|CERT/;

async function ollama({ model, fixed, prompt, signal, tag }, limit) {
  if (!PRICE[model]) throw fault(`값을 모르는 모델: ${model}`, "not_granted");
  if (!process.env.OLLAMA_API_KEY)
    throw fault("OLLAMA_API_KEY가 없다", "not_granted");
  await seat(signal);
  const chars = fixed.length + prompt.length,
    top = most(model, chars),
    used = paid() + maybe() + held,
    quit = new AbortController(),
    stop = () => quit.abort();
  held += top;
  let late = false,
    sent = false;
  const timer = setTimeout(() => ((late = true), stop()), limit);
  signal?.addEventListener("abort", stop);
  try {
    if (used + top > cap())
      throw fault(
        `상한 $${cap()}에 닿았다 (장부에 적힌 돈 $${paid().toFixed(3)}, 나갔을 수 있는 돈까지 $${used.toFixed(3)}, 이번 부름은 많아야 $${top.toFixed(3)})`,
        "not_granted",
      );
    const at = performance.now();
    sent = true;
    const res = await fetch(`${SERVER}/api/chat`, {
      method: "POST",
      headers: { Authorization: `Bearer ${process.env.OLLAMA_API_KEY}` },
      body: JSON.stringify({
        model,
        stream: false,
        think: false,
        options: { num_predict: LONGEST },
        messages: [
          { role: "system", content: fixed },
          { role: "user", content: prompt },
        ],
      }),
      signal: quit.signal,
    });
    if (!res.ok) {
      sent = res.status >= 500; // 4xx는 답을 만들기 전에 돌려보낸 것이라 돈이 안 나간다
      const why = (await res.text().catch(() => "")).slice(0, 200);
      throw fault(
        `ollama ${res.status} ${why}`.trim(),
        res.status === 429
          ? "rate_limited"
          : sent || res.status === 408
            ? "unknown"
            : "not_granted",
      );
    }
    const j = await res.json(),
      [a, b, c] = PRICE[model];
    const inn = j.prompt_eval_count ?? 0,
      hit = j.prompt_eval_cached_count ?? 0,
      out = j.eval_count ?? 0;
    if (inn)
      dense.set(model, Math.max(dense.get(model) ?? 0, (inn * 1.1) / chars));
    return {
      text: j.message?.content ?? "",
      ms: Math.round(performance.now() - at),
      inn,
      hit,
      out,
      usd: ((inn - hit) * a + hit * b + out * c) / 1e6,
      ...(j.done_reason === "length" && { short: true }), // 길이 상한에 걸려 잘린 답
      ...(j.message?.thinking && { thought: true }), // 끄라고 했는데도 생각을 적었다
    };
  } catch (e) {
    const cause = e.cause?.code ?? e.cause?.name ?? "",
      why = signal?.aborted
        ? "물린 물음"
        : late
          ? `${limit / 1000}초 안에 답이 없다`
          : `${e.message} ${cause}`.trim();
    // 값을 모른 채 끝난 부름도 장부에 남긴다. 상한은 이 돈까지 나간 것으로 보고 센다.
    if (sent && !UNSENT.test(cause))
      write({ via: "ollama", model, tag, usd: 0, maybe: top, why });
    // fetch가 끊길 때의 code는 숫자라, 위에서 붙인 글자 code만 그대로 넘긴다.
    throw fault(why, typeof e.code === "string" ? e.code : "unknown");
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener("abort", stop);
    held -= top;
    open--;
    for (const go of line.splice(0)) go();
  }
}
const key = (...x) =>
  createHash("sha256").update(x.join("\u0000")).digest("hex");

const nap = (ms, signal) =>
  new Promise((ok) => {
    const t = setTimeout(ok, ms);
    signal?.addEventListener("abort", () => (clearTimeout(t), ok()), {
      once: true,
    });
  });

/**
 * via는 claude, ollama, saved(녹화만 쓰고 없으면 멈춘다). signal이 울리면 부르던 것을 끈다.
 * fresh면 녹화가 있어도 새로 묻는다. 걸린 시간을 재는 방송에 쓴다.
 * tries는 많아야 몇 번 부를지, limit은 Ollama의 답 하나를 기다리는 시간(ms).
 */
export async function ask({ tries = 3, limit = 60000, fresh, ...q }) {
  const { via, model, fixed, prompt, tag, signal } = q,
    f = path.join(SAVED, key(model, fixed, prompt) + ".json");
  if (!fresh && fs.existsSync(f))
    return { ...JSON.parse(fs.readFileSync(f, "utf8")), saved: true };
  if (via === "saved") throw new Error("녹화해 둔 답이 없는 물음이다");
  if (!["claude", "ollama"].includes(via)) throw new Error(`모르는 길: ${via}`);
  let r;
  for (let i = 1; ; i++)
    try {
      r = await (via === "claude"
        ? claude(model, fixed, prompt, true, signal)
        : ollama(q, limit));
      break;
    } catch (e) {
      if (
        i >= tries ||
        signal?.aborted ||
        e.code === "not_granted" ||
        (via === "claude" && /limit/i.test(e.message))
      )
        throw e;
      await nap(3000 * i, signal);
      if (signal?.aborted) throw new Error("물린 물음");
    }
  fs.writeFileSync(f, JSON.stringify({ ...r, model, tag }));
  write({ via, model, tag, ...r, text: undefined });
  return r;
}
export const close = () => {
  for (const { p } of warm.values()) p.stdin.end();
  warm.clear();
};
