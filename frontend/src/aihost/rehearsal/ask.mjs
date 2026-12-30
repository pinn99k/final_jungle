// AI에게 묻는 길을 하나로 모은다. 같은 물음의 답은 녹화해 두고 다시 쓴다.
//   claude: 이 컴퓨터에 로그인된 Claude Code를 부른다
//   ollama: 쓴 돈이 AI_HOST_PAY에 적은 달러에 닿으면 부르지 않고 멈춘다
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
const PRICE = {
  "gemma4:31b": [0.14, 0.05, 0.4],
  "kimi-k3.1-pro": [2, 0.2, 10],
};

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
export const paid = () =>
  ledger().reduce((n, x) => n + (x.via === "ollama" ? x.usd : 0), 0);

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
async function ollama(model, fixed, prompt) {
  const cap = Number(process.env.AI_HOST_PAY ?? 0);
  if (paid() >= cap)
    throw new Error(
      `Ollama에 쓴 돈 $${paid().toFixed(3)}, 상한 $${cap}. 멈춘다`,
    );
  const at = performance.now();
  const res = await fetch("https://ollama.com/api/chat", {
    method: "POST",
    headers: { Authorization: `Bearer ${process.env.OLLAMA_API_KEY}` },
    body: JSON.stringify({
      model,
      stream: false,
      think: false,
      options: { num_predict: 1200 },
      messages: [
        { role: "system", content: fixed },
        { role: "user", content: prompt },
      ],
    }),
    signal: AbortSignal.timeout(60000),
  });
  if (!res.ok) throw new Error(`ollama ${res.status}`);
  const j = await res.json(),
    [a, b, c] = PRICE[model];
  const inn = j.prompt_eval_count ?? 0,
    hit = j.prompt_eval_cached_count ?? 0,
    out = j.eval_count ?? 0;
  return {
    text: j.message.content,
    ms: Math.round(performance.now() - at),
    inn,
    hit,
    out,
    usd: ((inn - hit) * a + hit * b + out * c) / 1e6,
  };
}
const key = (...x) =>
  createHash("sha256").update(x.join("\u0000")).digest("hex");

/** via는 claude, ollama, saved(녹화만 쓰고 없으면 멈춘다). signal이 울리면 부르던 것을 끈다. */
export async function ask({ via, model, fixed, prompt, tag, signal }) {
  const f = path.join(SAVED, key(model, fixed, prompt) + ".json");
  if (fs.existsSync(f))
    return { ...JSON.parse(fs.readFileSync(f, "utf8")), saved: true };
  if (via === "saved") throw new Error("녹화해 둔 답이 없는 물음이다");
  let r;
  for (let i = 0; ; i++)
    try {
      r = await (via === "claude"
        ? claude(model, fixed, prompt, true, signal)
        : ollama(model, fixed, prompt));
      break;
    } catch (e) {
      if (i >= 2 || signal?.aborted || /상한|limit/i.test(e.message)) throw e;
      await new Promise((ok) => setTimeout(ok, 3000 * (i + 1)));
    }
  fs.writeFileSync(f, JSON.stringify({ ...r, model, tag }));
  fs.appendFileSync(
    LEDGER,
    JSON.stringify({
      at: new Date().toISOString(),
      via,
      model,
      tag,
      ...r,
      text: undefined,
    }) + "\n",
  );
  return r;
}
export const close = () => {
  for (const { p } of warm.values()) p.stdin.end();
  warm.clear();
};
