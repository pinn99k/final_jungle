// 방송 한 편을 폴더 하나로 돌려 본다. AI는 부르지 않고, 물어볼 글을 내주고 답 JSON을 받는다.
//   node run.mjs start  <낸 폴더> padding 10        방송을 시작하고 지시문 둘을 낸 폴더에 만든다
//   node run.mjs next   <낸 폴더> 솔이|관리봇       그 역할의 차례가 오면 물음을 낸다
//   node run.mjs answer <낸 폴더> 솔이|관리봇 < 답.json
// 솔이는 Sonnet, 관리봇은 Haiku로 정해 두고 다듬었다. 끝나면 말, 채팅 정리, 기록, 브리핑이 폴더에 남는다.
import fs from "node:fs";
import path from "node:path";
import { Show } from "../core.js";
const [, , cmd, out, a, b] = process.argv;
const J = (f, z) =>
    fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, "utf8")) : z,
  W = (f, x) => {
    const p = path.join(out, f);
    fs.writeFileSync(
      p + ".tmp",
      typeof x === "string" ? x : JSON.stringify(x, null, 1),
    );
    fs.renameSync(p + ".tmp", p);
  };
const read = (d) => ({
  product: J(path.join(d, "product.json")),
  stories: J(path.join(d, "stories.json"), { stories: [] }),
  talk: J(path.join(d, "talk.json"), { items: [] }),
  regulars: J(path.join(d, "regulars.json"), { users: {} }),
});
function save(show, meta) {
  W("상태.json", { meta, state: show.s });
}
function go(show, meta, quiet) {
  const ev = J(path.join(meta.in, "events.json"), []).sort((x, y) => x.t - y.t);
  for (;;) {
    while (meta.i < ev.length && ev[meta.i].t <= show.s.now)
      show.push(ev[meta.i++]);
    const r = show.step();
    if (r.need) {
      save(show, meta);
      if (!quiet)
        console.log(
          `=== ${r.need === "bot" ? "관리봇" : "솔이"}에게 ===\n${r.prompt}`,
        );
      return;
    }
    if (r.end) {
      W("말.json", show.s.lines);
      W("채팅정리.json", show.tidy());
      W("기록.json", show.memory());
      W("브리핑.md", show.briefing());
      W("채팅창 글.json", show.s.botPosts);
      save(show, meta);
      if (!quiet)
        console.log(
          `방송 끝. 문장 ${show.s.lines.length}, AI 부른 횟수 ${JSON.stringify(show.s.calls)}`,
        );
      return;
    }
  }
}
const open = () => {
  const { meta, state } = J(path.join(out, "상태.json"));
  return [Show.load(read(meta.in), { minutes: meta.minutes }, state), meta];
};
const ROLE = { 관리봇: "bot", 솔이: "host" };
/** 역할이 정해져 있으면 그 역할의 차례가 올 때까지 기다린다. 두 AI가 나란히 붙을 수 있다. */
async function turn(who) {
  // "솔이@0-60"처럼 적으면 그 역할이 0번부터 59번까지만 맡는다. 긴 방송에서 말하는 AI를 바꿀 때 쓴다.
  const [role, part] = (who ?? "").split("@"),
    [from, to] = part ? part.split("-").map(Number) : [0, Infinity];
  for (let i = 0; i < 200; i++) {
    let x;
    try {
      x = open();
    } catch {
      await new Promise((r) => setTimeout(r, 100));
      continue;
    }
    const ask = x[0].s.asking;
    if (!ask) {
      console.log("방송 끝");
      return;
    }
    const n = x[0].s.calls[ROLE[role]] ?? 0;
    if (n >= to) {
      console.log("교대. 네 몫은 끝났다.");
      return;
    }
    if (!role || (ROLE[role] === ask.who && n >= from)) {
      console.log(
        `=== ${ask.who === "bot" ? "관리봇" : "솔이"}에게 ===\n${ask.prompt}`,
      );
      return;
    }
    await new Promise((r) => setTimeout(r, 500));
  }
  console.log("아직 차례가 아니다. next로 다시 기다린다.");
}
if (cmd === "start") {
  fs.mkdirSync(out, { recursive: true });
  const meta = { in: path.resolve(a), minutes: Number(b ?? 10), i: 0 },
    show = new Show(read(meta.in), { minutes: meta.minutes }),
    f = show.fixed();
  W("관리봇 지시문.md", f.bot);
  W("솔이 지시문.md", f.host);
  go(show, meta);
} else if (cmd === "next") await turn(a);
else if (cmd === "answer") {
  const [show, meta] = open(),
    raw = fs.readFileSync(0, "utf8"),
    ask = show.s.asking;
  let x = null;
  if (!ask) {
    console.log("방송 끝");
    process.exit();
  }
  if (a && ROLE[a.split("@")[0]] !== ask.who) {
    console.log("지금은 네 차례가 아니다.");
    process.exit(1);
  }
  try {
    x = JSON.parse(raw.slice(raw.indexOf("{"), raw.lastIndexOf("}") + 1));
  } catch {
    /* 모양이 틀리면 빈 답으로 본다. 검사에서 다시 묻는다. */
  }
  fs.appendFileSync(
    path.join(out, "오간 글.jsonl"),
    JSON.stringify({
      t: show.s.now,
      who: ask.who,
      prompt: ask.prompt,
      answer: x ?? raw,
    }) + "\n",
  );
  show.give(x);
  go(show, meta, true);
  await turn(a);
}
