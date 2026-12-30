// 연습 방송 한 편을 터미널에서 처음부터 끝까지 돌린다. 화면도 소리도 없다.
//   node auto.mjs <시나리오> <분> <낸 폴더> [claude|gemma|saved]
//   시나리오가 padding:2면 손님만 다른 events-2.json으로 돈다.
//   saved는 AI를 부르지 않고 녹화한 답만 쓴다. 같은 방송이 0원에 다시 나온다.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { Show } from "../core.js";
import { ask, close, parse } from "./ask.mjs";
import { script } from "./script.mjs";

const [, , which, minutes, out, use = "claude"] = process.argv;
const [name, set] = which.split(":");
const MODELS = {
  claude: { via: "claude", host: "claude-sonnet-5-6", bot: "claude-haiku-5-5" },
  gemma: { via: "ollama", host: "gemma4:31b", bot: "gemma4:31b" },
};
const m =
  use === "saved"
    ? { ...MODELS[process.argv[6] ?? "claude"], via: "saved" }
    : MODELS[use];
const here = path.join(path.dirname(fileURLToPath(import.meta.url)), name);
const J = (f, z) => {
  const p = path.join(here, f + ".json");
  return fs.existsSync(p) ? JSON.parse(fs.readFileSync(p, "utf8")) : z;
};
fs.mkdirSync(out, { recursive: true });
const W = (f, x) =>
  fs.writeFileSync(
    path.join(out, f),
    typeof x === "string" ? x : JSON.stringify(x, null, 1),
  );

const show = new Show(
  {
    product: J("product"),
    stories: J("stories", { stories: [] }),
    talk: J("talk", { items: [] }),
    regulars: J("regulars", { users: {} }),
  },
  { minutes: Number(minutes) },
);
const fixed = show.fixed(),
  events = J(set ? `events-${set}` : "events", []).sort((x, y) => x.t - y.t);
const calls = path.join(out, "calls.jsonl");
fs.writeFileSync(calls, "");
let i = 0,
  n = 0;
for (;;) {
  while (i < events.length && events[i].t <= show.s.now) show.push(events[i++]);
  const r = show.step();
  if (r.need) {
    const a = await ask({
      via: m.via,
      model: m[r.need],
      fixed: fixed[r.need],
      prompt: r.prompt,
      tag: `${name}:${r.need}`,
    });
    const x = parse(a.text);
    fs.appendFileSync(
      calls,
      JSON.stringify({
        n: n++,
        t: show.s.now,
        who: r.need,
        ms: a.ms,
        usd: a.usd,
        inn: a.inn,
        hit: a.hit,
        out: a.out,
        saved: a.saved,
        badJson: !x,
        text: a.text,
        prompt: r.prompt,
        state: show.s,
      }) + "\n",
    );
    if (n % 10 === 0)
      console.log(
        `${name} ${Math.round(show.s.now)}초, 물음 ${n}, 말 ${show.s.lines.length}`,
      );
    show.give(x);
  }
  if (r.end) break;
}
W("lines.json", show.s.lines);
W("chats.json", show.s.chats ?? []);
W("방송.txt", script(show, events));
W("briefing.md", show.briefing());
W("memory.json", show.memory());
close();
console.log(
  `${name} 끝. 말 ${show.s.lines.length}, 물음 ${JSON.stringify(show.s.calls)}`,
);
