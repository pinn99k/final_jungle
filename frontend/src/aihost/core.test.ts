import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
// @ts-expect-error 엔진은 JS로 쓴 시제품이라 타입이 없다
import { Show } from "./core.js";

const read = (set: string, name: string) =>
  JSON.parse(
    readFileSync(
      new URL(`./rehearsal/${set}/${name}.json`, import.meta.url),
      "utf8",
    ),
  );
const input = (set: string) => ({
  product: read(set, "product"),
  stories: read(set, "stories"),
  talk: read(set, "talk"),
  regulars: read(set, "regulars"),
});

/** 화면에 상품이 보이는 채로 멈춰 있는 방송. */
function standing(set: string, product: string) {
  const show = new Show(input(set), { minutes: 10 });
  show.s.started = true;
  show.s.product = product;
  show.s.shown = { name: product, t: 0 };
  return show;
}
const [POT, PAN, FLASK] = [
  "얕은 무쇠 전골냄비 3.1L",
  "인덕션 코팅 프라이팬 22cm 레드",
  "펌프식 스테인리스 보온병 1.9L",
];

/** AI 대신 뜻 없는 문장을 돌려주며 방송 한 편을 끝까지 돌린다. */
function rehearse(set: string) {
  const show = new Show(input(set), { minutes: 10 });
  const events = read(set, "events");
  let next = 0;
  let n = 0;
  for (;;) {
    while (next < events.length && events[next].t <= show.s.now)
      show.push(events[next++]);
    const step = show.step();
    if (step.end) return { show, events };
    if (step.need === "host") {
      n++;
      const mark = String.fromCharCode(
        0xac00 + n * 7,
        0xac00 + n * 13,
        0xac00 + n * 29,
      );
      show.give({
        say: [`${mark} 첫 문장이에요 ${mark}.`, `${mark} 둘째 문장을 말해요.`],
      });
    } else if (step.need === "bot") {
      const ids = [
        ...step.prompt.split("[새 채팅]")[1].matchAll(/^(c\d+) /gm),
      ].map((m) => m[1]);
      show.give({
        topics: ids.map((id) => ({
          id: `n${id}`,
          label: `${id} 물음`,
          kind: "질문",
          answer: "답",
        })),
        chats: ids.map((id) => ({ id, topic: `n${id}` })),
      });
    }
  }
}

for (const set of ["padding", "kitchen"])
  test(`방송 한 편이 끝까지 돌고 말이 겹치지 않는다 (${set})`, () => {
    const { show, events } = rehearse(set);
    const lines = show.s.lines;
    assert.ok(lines.at(-1).end > 560 && lines.at(-1).end < 620);
    for (let i = 1; i < lines.length; i++)
      assert.ok(lines[i].start >= lines[i - 1].end - 0.05);
    const chats = events.filter(
      (e: { type: string; t: number }) =>
        e.type === "chat" && e.t < lines.at(-1).start,
    ).length;
    assert.ok(chats > 50 && show.s.chats.length >= chats);
    assert.ok(
      show.s.chats.every((c: { state: string }) => c.state !== "새 글"),
    );
  });

test("욕설, 링크, 전화번호, 도배를 가린다", () => {
  const show = standing("kitchen", POT);
  const state = (t: number, text: string) =>
    show.hear({ t, name: "가", text }).why;
  assert.equal(state(1, "씨 발 비싸"), "욕설");
  assert.equal(state(2, "여기서 사세요 http://sale.example"), "광고, 링크");
  assert.equal(state(3, "010-1234-0000 연락"), "전화번호");
  assert.equal(state(4, "뚜껑 있어요?"), undefined);
  assert.equal(state(5, "뚜껑 있어요?"), "도배");
});

test("이름 없는 물음은 그 손님이 바로 앞에서 말하던 상품으로 본다", () => {
  const show = standing("kitchen", POT);
  const on = (t: number, name: string, text: string) =>
    show.hear({ t, name, text }).on;
  assert.equal(on(10, "가", "프라이팬 얼마예요?"), PAN);
  assert.equal(on(40, "가", "긁히진 않나요"), PAN);
  assert.equal(on(41, "나", "이거 무거워요?"), POT);
  assert.equal(on(45, "다", "1.9L면 몇 잔이에요"), FLASK);
  assert.equal(on(400, "가", "뚜껑 있어요?"), POT);
});

test("망설이는 손님에게는 그 손님이 물었던 상품을 알려 준다", () => {
  const show = standing("kitchen", POT);
  for (const [t, text] of [
    [10, "보온병 은색뿐이에요?"],
    [20, "보온병 얼마예요"],
    [300, "흠 살까말까"],
  ] as const)
    show.hear({ t, name: "가", text });
  show.s.now = 302;
  const chats = show.given();
  show.sort({
    topics: chats.map((c: { id: string; text: string }) => ({
      id: `n${c.id}`,
      label: c.text,
      kind: "고민",
    })),
    chats: chats.map((c: { id: string }) => ({ id: c.id, topic: `n${c.id}` })),
  });
  const topic = show.s.topics.at(-1).id;
  const prompt = show.hostTurn({ do: "답", kind: "답", topic, also: [] });
  assert.match(prompt, /망설이는 것도 보온병이다/);
});

test("사실에 없는 숫자를 말하면 되돌린다", () => {
  const show = standing("kitchen", POT);
  const beat = { do: "상품 이야기", kind: "상품", product: POT, cap: 90 };
  assert.match(
    show.check({ say: ["이 냄비는 무게가 7.7kg이라 묵직해요."] }, beat).join(),
    /사실에 없다/,
  );
  assert.deepEqual(
    show.check({ say: ["이 냄비는 5.5kg이라 두 손으로 들어요."] }, beat),
    [],
  );
});

test("남은 수는 말하기 직전의 수로 고쳐 쓴다", () => {
  const show = standing("kitchen", POT);
  show.push({ t: 5, type: "stock", product: PAN, left: 2 });
  assert.equal(
    show.recount("프라이팬은 아직 남아 있어요."),
    "프라이팬은 지금 2개 남았어요.",
  );
  show.push({ t: 6, type: "stock", product: PAN, left: 0 });
  assert.equal(
    show.recount("프라이팬은 아직 남아 있어요."),
    "프라이팬은 방금 다 나갔어요.",
  );
});
