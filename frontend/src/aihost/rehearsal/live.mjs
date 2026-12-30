// 터미널에서 방송을 보며 직접 끼어든다. 실제 시계로 돌고 소리는 없다. AI는 Ollama만 부른다.
//   AI_HOST_PAY=달러 node --env-file=키파일 live.mjs [padding|kitchen] [분] [손님] <솔이의 모델>
//   "손님"을 붙이면 지어낸 손님들도 같이 떠든다. 모델만 바꾸면 손님, 상품, 시작 조건이 똑같은 방송이 나온다.
//   오간 말과 AI의 답은 rehearsal/out/월일-시분-모델.out에 적힌다. 자판이 없어도 끝까지 돌고, 못 끝내면 1로 끝난다.
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import readline from "node:readline";
import { fileURLToPath } from "node:url";
import { Live } from "../live.js";
import {
  ask,
  cap,
  fault,
  HOME,
  ledger,
  maybe,
  paid,
  parse,
  PRICE,
  RUN,
} from "./ask.mjs";
import { script, what } from "./script.mjs";

const HELP = `
  그냥 쓰면 "동글이"의 채팅이에요. 다른 손님으로 쓰려면   모카: 사이즈 어떻게 골라요
  /주문 구스 M              한 벌이 팔려요
  /재고 구스 M 2            남은 수를 바꿔요
  /할인 구스 199000 90      90초 동안 199,000원 (초를 빼면 /할인끝 할 때까지)
  /할인끝 구스
  /사장님 봉투는 무료예요    사장님이 AI에게 적는 글
  /끝                       마무리하고 끝내요
  /도움
`;
const ME = "동글이",
  SEED = 7; // 모델끼리 견주려고 늘 같은 수로 시작한다
const usd = (n) => `$${n.toFixed(4)}`;
const HERE = path.dirname(fileURLToPath(import.meta.url));
const words = process.argv.slice(2),
  crowd = words.includes("손님"),
  brain = words.find((x) => PRICE[x]),
  [name = "padding", minutes = "10", ...rest] = words.filter(
    (x) => x !== "손님" && x !== brain,
  ),
  here = path.join(HERE, name);

/** 방송을 켜기 전에 막는 까닭. 여기서 막히면 AI를 한 번도 부르지 않는다. */
const no = !brain
  ? `솔이의 모델을 적어 주세요: ${Object.keys(PRICE).join(" 또는 ")}`
  : rest.length || !(Number(minutes) > 0)
    ? `모르는 말이 섞였어요: ${[minutes, ...rest].join(" ")}`
    : !fs.existsSync(path.join(here, "product.json"))
      ? `상품 폴더가 없어요: ${name}`
      : !process.env.OLLAMA_API_KEY
        ? "OLLAMA_API_KEY가 없어요. node --env-file로 키 파일을 이어 주세요."
        : paid() + maybe() >= cap()
          ? `상한에 걸려 시작하지 않았어요. AI_HOST_PAY=${cap()}달러인데 장부에는 이미 ${usd(paid() + maybe())}가 있어요. 상한은 장부에 쌓인 돈 전체를 막아요.`
          : null;
console.log(
  `장부 폴더: ${HOME}\n지금까지 Ollama에 쓴 돈 ${usd(paid())}, 못 적었지만 나갔을 수 있는 돈 많아야 ${usd(maybe())}, 상한 $${cap()}${
    ledger().length
      ? ""
      : "\n이 폴더의 장부는 비어 있어요. 전에 방송을 돌린 적이 있으면 AI_HOST_RECORDS가 그때와 다른 거예요."
  }`,
);
if (no) {
  console.log(no);
  process.exit(2);
}

const J = (f) =>
  JSON.parse(fs.readFileSync(path.join(here, f + ".json"), "utf8"));
const input = {
  product: J("product"),
  stories: J("stories"),
  talk: J("talk"),
  regulars: J("regulars"),
};
const events = crowd ? J("events") : [];
const MODEL = { host: brain, bot: "gemma4:31b" },
  WHO = { host: "솔이", bot: "관리봇" };

// 공개 레포에 올리는 기록이라, 키가 섞이면 지우고 컴퓨터의 폴더 이름은 적지 않는다.
const two = (n) => String(n).padStart(2, "0"),
  day = new Date(),
  stem = path.join(
    HERE,
    "out",
    `${two(day.getMonth() + 1)}${two(day.getDate())}-${two(day.getHours())}${two(day.getMinutes())}-${brain.replace(/[^\w.-]/g, "-")}`,
  );
let OUT = `${stem}.out`;
fs.mkdirSync(path.dirname(OUT), { recursive: true });
for (let i = 2; ; i++)
  try {
    fs.writeFileSync(OUT, "", { flag: "wx" }); // 있던 기록에 이어 적지 않는다
    break;
  } catch (e) {
    if (e.code !== "EEXIST") throw e;
    OUT = `${stem}-${i}.out`;
  }
const save = (x) =>
  fs.appendFileSync(
    OUT,
    x.replaceAll(process.env.OLLAMA_API_KEY, "(키)") + "\n",
  );
const log = (x) =>
  save(
    `${two(Math.floor(live.t / 60))}:${(live.t % 60).toFixed(1).padStart(4, "0")} ${x}`,
  );
let version = "모름";
try {
  version = execFileSync("git", ["rev-parse", "--short", "HEAD"], {
    cwd: HERE,
    stdio: ["ignore", "pipe", "ignore"],
  })
    .toString()
    .trim();
} catch {
  /* git이 없어도 방송은 돈다 */
}
save(
  `연습 방송: ${name}, ${minutes}분, 손님 ${crowd ? `있음(채팅과 일 ${events.length}개)` : "없음"}, 시작 수 ${SEED}, 엔진 ${version}
솔이 ${MODEL.host}, 관리봇 ${MODEL.bot}, 상한 $${cap()}, 시작할 때 장부 ${usd(paid())}
`,
);

let typing = true; // 자판(또는 이어 준 글)이 아직 열려 있는지
const rl = readline.createInterface({
  input: process.stdin,
  output: process.stdout,
  prompt: "> ",
});
const print = (x) => {
  if (!typing) return console.log(x);
  readline.clearLine(process.stdout, 0);
  readline.cursorTo(process.stdout, 0);
  console.log(x);
  rl.prompt(true);
};
const gray = (x) => `\x1b[90m${x}\x1b[0m`,
  bold = (x) => `\x1b[1m${x}\x1b[0m`;
const done = [];
const told = new Set();
const calls = new Set(), // 지금 부르고 있는 것
  quit = new AbortController(),
  unread = { host: 0, bot: 0 }; // 잇달아 못 읽은 답
let live,
  seen = 0,
  over = false,
  froze = 0, // 프로그램이 통째로 멈춰 있던 시간(초)
  why = null; // 마지막으로 못 부른 까닭

async function call(role, prompt, signal) {
  const at = live.t;
  let r;
  try {
    r = await ask({
      via: "ollama",
      model: MODEL[role],
      fixed: live.fixed[role],
      prompt,
      tag: `live:${role}`,
      signal: signal ? AbortSignal.any([signal, quit.signal]) : quit.signal,
      fresh: true,
      tries: 2,
    });
  } catch (e) {
    log(`    · ${WHO[role]} 못 받음: ${e.message}`);
    if (!signal?.aborted && !quit.signal.aborted) why = e.message;
    throw e;
  }
  const x = parse(r.text);
  const redo = prompt.split("[다시]")[1]?.trim().split("\n").slice(1).join(" ");
  log(
    `    · ${WHO[role]} ${(r.ms / 1000).toFixed(1)}초, 물은 때 ${at.toFixed(1)}, 글 ${r.inn}(저장된 것 ${r.hit})>${r.out}, ${usd(r.usd)}${r.short ? ", 잘림" : ""}${r.thought ? ", 생각을 적음" : ""}${redo ? `, 고쳐 쓴 까닭: ${redo}` : ""}\n          ${x ? JSON.stringify(x) : `못 읽은 답: ${JSON.stringify(r.text.slice(0, 600))}`}`,
  );
  unread[role] = x ? 0 : unread[role] + 1;
  if (unread[role] >= 3) {
    why = `${WHO[role]}(${MODEL[role]})의 답을 세 번 잇달아 못 읽었다`;
    throw fault(why, "not_granted"); // 헛돈을 쓰지 않게 멈춘다
  }
  return r.text;
}

/** 이번 방송에서 부른 횟수, 걸린 시간, 돈. */
function bill() {
  const all = ledger(),
    mine = all.filter((x) => x.run === RUN),
    lost = mine.filter((x) => x.maybe),
    add = (list, key) => list.reduce((n, x) => n + (x[key] ?? 0), 0);
  const role = (r) => {
    const got = mine.filter((x) => x.tag === `live:${r}` && !x.maybe),
      sec = got.map((x) => x.ms / 1000).sort((a, b) => a - b),
      odd = [
        ["잘린 답", got.filter((x) => x.short).length],
        ["생각을 적은 답", got.filter((x) => x.thought).length],
      ].filter(([, n]) => n);
    return `- ${WHO[r]} ${MODEL[r]}: ${got.length}번, ${
      sec.length
        ? `평균 ${(add(got, "ms") / 1000 / sec.length).toFixed(1)}초, 가운데 ${sec[sec.length >> 1].toFixed(1)}초, 가장 느린 것 ${sec.at(-1).toFixed(1)}초, `
        : ""
    }${usd(add(got, "usd"))}${odd.map(([k, n]) => `, ${k} ${n}개`).join("")}`;
  };
  const whys = {};
  for (const x of lost) whys[x.why] = (whys[x.why] ?? 0) + 1;
  return [
    "부른 횟수와 돈",
    role("host"),
    role("bot"),
    `- 이번 방송 ${usd(add(mine, "usd"))}, 고쳐 쓰게 한 것 ${live.show.s.calls.retry}번, Claude를 부른 것 ${mine.filter((x) => x.via === "claude").length}번`,
    ...(lost.length
      ? [
          `- 중간에 끊은 ${lost.length}번은 값을 못 받아 위에 안 들어갔어요. 돈이 나갔을 수 있고, 많아야 ${usd(add(lost, "maybe"))}예요. (${Object.entries(
            whys,
          )
            .map(([k, n]) => `${k} ${n}번`)
            .join(", ")})`,
        ]
      : []),
    ...Object.keys(PRICE).map(
      (m) =>
        `- 장부 전체 ${m}: ${usd(
          add(
            all.filter((x) => x.via === "ollama" && x.model === m),
            "usd",
          ),
        )}`,
    ),
    `- 장부 전체 합 ${usd(paid())}, 못 적었지만 나갔을 수 있는 돈 많아야 ${usd(maybe())}, 상한 $${cap()}`,
  ].join("\n");
}

/** 방송을 닫고 한 말, 리포트, 쓴 돈을 남긴다. broke가 있으면 끝까지 못 간 것이다. */
async function end(broke, code = 1) {
  if (over) return;
  over = true;
  live.stop?.abort();
  if (broke) {
    live.pause();
    quit.abort();
  } else {
    // 끝인사 동안 온 글을 관리봇이 아직 읽고 있으면 잠깐 기다린다.
    const late = setTimeout(() => quit.abort(), 20000);
    await Promise.allSettled(calls);
    clearTimeout(late);
  }
  await Promise.allSettled(calls);
  const show = live.show,
    text = script(show, done),
    dir = path.join(
      HOME,
      "live",
      new Date().toISOString().slice(0, 19).replace(/\D/g, ""),
    ),
    last = broke
      ? `방송을 끝까지 못 했어요. ${Math.floor(live.t / 60)}분 ${Math.floor(live.t % 60)}초에 멈췄어요. 까닭: ${broke}`
      : `방송이 끝까지 갔어요. ${Math.floor(live.t / 60)}분 ${Math.floor(live.t % 60)}초.${froze ? ` 그사이 프로그램이 모두 ${froze}초 멈춰 있었어요.` : ""}`;
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, "방송.txt"), text);
  fs.writeFileSync(path.join(dir, "리포트.md"), show.briefing());
  save(
    `\n===== 방송에서 들린 것 =====\n${text}\n===== 리포트 =====\n${show.briefing()}\n===== 셈 =====\n${bill()}\n${last}`,
  );
  typing = false;
  console.log(
    `\n${show.briefing()}\n${bill()}\n${last}\n올릴 기록: ${path.relative(process.cwd(), OUT)}`,
  );
  // 다른 프로그램이 화면 글을 받아 갈 때 끝이 잘리지 않게, 다 내보낸 뒤 끈다.
  process.stdout.write("", () => process.exit(broke ? code : 0));
}
live = new Live(
  input,
  { minutes: Number(minutes), crowd: events, seed: SEED },
  (role, prompt, signal) => {
    const p = call(role, prompt, signal);
    calls.add(p);
    p.catch(() => {}).finally(() => calls.delete(p));
    return p;
  },
  {
    line: (l) => {
      print(bold(`솔이  ${l.text}`) + gray(`  ${l.product}`));
      log(
        `솔이  ${l.text}  [${l.product}]${l.energy < 1 ? ` 기운 ${l.energy}` : ""}`,
      );
    },
    idle: () => log("    · 할 말이 준비되지 않아 조용함"),
    air: () => log("    · 방송 켜짐"),
    change: () => {
      const s = live.show.s;
      for (const e of events) {
        if (told.has(e) || live.crowd.includes(e) || e.t > live.t) continue;
        told.add(e);
        if (!what(e)) continue;
        done.push(e);
        print(gray(`      ${what(e)}`));
        log(`          ${what(e)}`);
      }
      for (; seen < s.chats.length; seen++) {
        const c = s.chats[seen];
        print(gray(`      ${c.name}: ${c.text}`));
        log(`          ${c.name}: ${c.text}`);
      }
      // 화면이라면 보였을 것: 가린 채팅과 관리봇이 채팅창에 단 글.
      for (const c of s.chats) {
        if (told.has(c.id)) continue;
        const wrote = c.why?.match(/^채팅창에 글로 답함: (.*)/s)?.[1];
        if (c.state !== "가림" && !wrote) continue;
        told.add(c.id);
        const x = wrote
          ? `관리봇이 ${c.name}에게 글로: ${wrote}`
          : `(가렸어요: ${c.name}의 "${c.text}", ${c.why})`;
        print(gray(`      ${x}`));
        log(`          ${x}`);
      }
    },
    end: () => end(),
    error: (code, on) => {
      if (over) return;
      if (on === false) return end(why ?? code);
      print(gray(`AI를 못 불렀어요 (${why ?? code}). 다시 불러요.`));
    },
  },
);

function push(e) {
  done.push({ ...e, t: live.t });
  live.push(e);
  print(gray(`      ${what(e)}`));
  log(`          ${what(e)}`);
}
function command(text) {
  const show = live.show,
    [, cmd, rest = ""] = text.match(/^\/(\S+)\s*(.*)$/) ?? [],
    w = rest.split(/\s+/).filter(Boolean),
    p = show.prod(w[0]);
  if (cmd === "끝") {
    for (const e of live.crowd) told.add(e); // 이제 오지 않을 손님들
    live.finish();
    return print(gray("마무리해요. 끝인사를 하고 리포트가 나와요."));
  }
  if (cmd === "사장님" && rest) return push({ type: "owner", text: rest });
  if (!["주문", "재고", "할인", "할인끝"].includes(cmd)) return print(HELP);
  if (!p)
    return print(
      gray(
        `상품을 못 찾았어요. ${Object.values(show.short).join(", ")} 가운데 하나를 적어 주세요.`,
      ),
    );
  if (cmd === "할인끝") return push({ type: "sale", product: p.name });
  if (cmd === "할인") {
    if (!(+w[1] > 0 && +w[1] < p.price))
      return print(
        gray(`원래 값 ${p.price}원보다 싼 값을 숫자로 적어 주세요.`),
      );
    return push({
      type: "sale",
      product: p.name,
      price: +w[1],
      sec: +w[2] || undefined,
    });
  }
  const sizes = (p.options ?? []).map((o) => o.size).filter(Boolean),
    size = sizes.length ? w[1]?.toUpperCase() : null,
    left = show.s.stock[`${p.name}|${size ?? p.options?.[0]?.color ?? ""}`];
  if (sizes.length && !sizes.includes(size))
    return print(gray(`사이즈를 적어 주세요: ${sizes.join(", ")}`));
  if (cmd === "재고")
    return push({
      type: "stock",
      product: p.name,
      size,
      left: Math.max(0, Number(w.at(-1)) || 0),
    });
  if (left === 0) return print(gray("다 나가서 주문이 안 돼요."));
  push({ type: "order", product: p.name, size, name: ME });
  push({ type: "stock", product: p.name, size, left: left - 1 });
}
rl.on("line", (x) => {
  const text = x.trim();
  if (over) return;
  if (text.startsWith("/")) command(text);
  else if (text) {
    const [, who, said] = text.match(/^([^:\s]{1,10}):\s*(.+)$/) ?? [
      null,
      ME,
      text,
    ];
    live.push({ type: "chat", name: who, text: said });
  }
  rl.prompt();
});
// 사람이 자판에서 끄면 여기까지를 남기고 끝낸다. 자판 없이 켜졌으면 닫혀도 방송은 그대로 간다.
rl.on("close", () => {
  typing = false;
  if (process.stdin.isTTY) end("사람이 껐다", 130);
});
for (const x of ["SIGINT", "SIGTERM"])
  process.on(x, () => end("밖에서 껐다", 130));
console.log(HELP);
console.log(
  gray(
    `솔이 ${MODEL.host}, 관리봇 ${MODEL.bot}. 방송 속 시각은 ${input.product.now}이에요. 첫 말이 나오기까지 10초쯤 걸려요.`,
  ),
);
rl.prompt();
live.play(null);
// 컴퓨터가 잠들거나 화면 글이 막혀 프로그램이 서면 방송 시계도 함께 서서 기록에 안 보인다. 실제 시계로 따로 잰다.
let beat = Date.now();
setInterval(() => {
  const now = Date.now(),
    lost = Math.round((now - beat - 1000) / 1000);
  if (lost >= 3) {
    froze += lost;
    log(
      `    · 프로그램이 ${lost}초 멈췄다 이어짐 (${new Date(beat).toLocaleTimeString("ko-KR")}부터)`,
    );
  }
  beat = now;
}, 1000);
