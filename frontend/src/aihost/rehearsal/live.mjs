// 터미널에서 방송을 보며 직접 끼어든다. 실제 시계로 돌고 소리는 없다.
//   node live.mjs [padding|kitchen] [분] [손님]     "손님"을 붙이면 지어낸 손님들도 같이 떠든다
import fs from "node:fs";
import path from "node:path";
import readline from "node:readline";
import { fileURLToPath } from "node:url";
import { Live } from "../live.js";
import { ask, close, HOME } from "./ask.mjs";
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
const ME = "동글이";
const args = process.argv.slice(2),
  crowd = args.includes("손님"),
  [name = "padding", minutes = 10] = args.filter((x) => x !== "손님");
const here = path.join(path.dirname(fileURLToPath(import.meta.url)), name);
const J = (f) =>
  JSON.parse(fs.readFileSync(path.join(here, f + ".json"), "utf8"));
const input = {
  product: J("product"),
  stories: J("stories"),
  talk: J("talk"),
  regulars: J("regulars"),
};
const MODEL = { host: "claude-sonnet-5-6", bot: "claude-haiku-5-5" };

const rl = readline.createInterface({
  input: process.stdin,
  output: process.stdout,
  prompt: "> ",
});
const print = (x) => {
  readline.clearLine(process.stdout, 0);
  readline.cursorTo(process.stdout, 0);
  console.log(x);
  rl.prompt(true);
};
const gray = (x) => `\x1b[90m${x}\x1b[0m`,
  bold = (x) => `\x1b[1m${x}\x1b[0m`;
const done = [];
const told = new Set();
let live,
  seen = 0;

function end() {
  const show = live.show,
    out = path.join(
      HOME,
      "live",
      new Date().toISOString().slice(0, 19).replace(/\D/g, ""),
    );
  fs.mkdirSync(out, { recursive: true });
  fs.writeFileSync(path.join(out, "방송.txt"), script(show, done));
  fs.writeFileSync(path.join(out, "리포트.md"), show.briefing());
  print(
    `\n${show.briefing()}\n${gray(`오간 말을 모두 적은 파일: ${path.join(out, "방송.txt")}`)}`,
  );
  close();
  rl.close();
  process.exit();
}
live = new Live(
  input,
  { minutes: Number(minutes), crowd: crowd ? J("events") : [] },
  async (role, prompt) =>
    (
      await ask({
        via: "claude",
        model: MODEL[role],
        fixed: live.fixed[role],
        prompt,
        tag: `live:${role}`,
      })
    ).text,
  {
    line: (l) => print(bold(`솔이  ${l.text}`) + gray(`  ${l.product}`)),
    idle: () => {},
    change: () => {
      const s = live.show.s;
      for (; seen < s.chats.length; seen++)
        print(gray(`      ${s.chats[seen].name}: ${s.chats[seen].text}`));
      // 화면이라면 보였을 것: 가린 채팅과 관리봇이 채팅창에 단 글.
      for (const c of s.chats) {
        if (told.has(c.id)) continue;
        const wrote = c.why?.match(/^채팅창에 글로 답함: (.*)/s)?.[1];
        if (c.state !== "가림" && !wrote) continue;
        told.add(c.id);
        print(
          gray(
            wrote
              ? `      관리봇이 ${c.name}에게 글로: ${wrote}`
              : `      (가렸어요: ${c.name}의 "${c.text}", ${c.why})`,
          ),
        );
      }
    },
    end,
    error: (code, on) =>
      print(
        gray(
          `AI를 못 불렀어요 (${code}).${on === false ? " 방송을 멈췄어요. /끝 을 치세요." : " 다시 불러요."}`,
        ),
      ),
  },
);

function push(e) {
  done.push({ ...e, t: live.t });
  live.push(e);
  print(gray(`      ${what(e)}`));
}
function command(text) {
  const show = live.show,
    [, cmd, rest = ""] = text.match(/^\/(\S+)\s*(.*)$/) ?? [],
    w = rest.split(/\s+/).filter(Boolean),
    p = show.prod(w[0]);
  if (cmd === "끝")
    return live.running
      ? (live.finish(),
        print(gray("마무리해요. 끝인사를 하고 리포트가 나와요.")))
      : end();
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
rl.on("close", () => (close(), process.exit()));
console.log(HELP);
console.log(
  gray(
    `방송 속 시각은 ${input.product.now}이에요. 첫 말이 나오기까지 10초쯤 걸려요.`,
  ),
);
rl.prompt();
live.play(null);
