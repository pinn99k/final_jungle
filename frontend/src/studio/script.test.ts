import assert from "node:assert/strict";
import { test } from "node:test";
import {
  answersOf,
  groupStories,
  linesOf,
  sourceOf,
  withPrice,
} from "./script.ts";

const from = (...facts: string[]) => sourceOf({ facts, edited: false });

test("말의 근거를 상품 정보의 칸 이름으로 적는다", () => {
  assert.equal(from("p1001.price"), "상품 정보의 가격");
  assert.equal(
    from("p985.name", "p985.파는 크기"),
    "상품 정보의 이름, 파는 크기",
  );
  // 칸 이름에 점이 들어 있어도 뒤가 잘리지 않는다.
  assert.equal(from("p982.겉감. 안감"), "상품 정보의 겉감. 안감");
  assert.equal(from("p1.무게", "p2.무게"), "상품 정보의 무게");
});

test("기업의 답과 고친 말은 상품 정보라고 적지 않는다", () => {
  assert.equal(from("q1"), "사장님이 채운 답");
  assert.equal(from("q1", "p1001.무게"), "상품 정보의 무게, 사장님이 채운 답");
  assert.equal(
    sourceOf({ facts: ["p1001.price"], edited: true }),
    "사장님이 고친 말",
  );
  assert.equal(from(), "");
});

test("대본은 AI가 정한 상품 순서로 묶고 상품 없는 이야기는 맨 뒤에 둔다", () => {
  const stories = [null, 1, 2, 1, null].map((productId, id) => ({
    id,
    productId,
    event: null,
  }));
  const seen = groupStories(stories, [2, 1, 3]).map(
    ({ productId, stories }) => [productId, stories.map(({ id }) => id)],
  );
  assert.deepEqual(seen, [
    [2, [2]],
    [1, [1, 3]],
    [null, [0, 4]],
  ]);
});

test("T-322-34 일이 생겼을 때 하는 말은 인사와 섞지 않고 맨 뒤에 따로 묶는다", () => {
  const stories = [
    { id: "s1", productId: null, event: "SOLD_OUT" as const },
    { id: "s2", productId: null, event: null },
    { id: "s3", productId: 1, event: null },
  ];
  assert.deepEqual(
    groupStories(stories, [1]).map(({ forEvents, stories }) => [
      forEvents,
      stories.map(({ id }) => id),
    ]),
    [
      [false, ["s3"]],
      [false, ["s2"]],
      [true, ["s1"]],
    ],
  );
});

test("고친 글은 한 줄이 예시 하나이고 빈 줄은 버린다", () => {
  assert.deepEqual(linesOf(" 첫 문장이에요. \r\n\n  둘째예요.\n"), [
    "첫 문장이에요.",
    "둘째예요.",
  ]);
  assert.deepEqual(linesOf(" \n "), []);
});

test("비운 답은 빈 글자가 아니라 null로 보낸다", () => {
  const questions = ["q1", "q2", "q3"].map((id) => ({ id, answer: null }));
  assert.deepEqual(answersOf(questions, { q1: " 네 ", q2: "  " }), [
    { id: "q1", answer: "네" },
    { id: "q2", answer: null },
    { id: "q3", answer: null },
  ]);
});

test("전에 적은 답은 손대지 않으면 그대로 보내고, 지웠으면 null로 보낸다", () => {
  const questions = ["q1", "q2", "q3", "q4"].map((id) => ({
    id,
    answer: "오늘만 무료 배송이에요.",
  }));
  const written = {
    q2: " 3일 안에 보내요. ",
    q3: null,
    // 고치다가 되돌렸다.
    q4: undefined,
  };
  assert.deepEqual(
    answersOf(questions, written).map(({ answer }) => answer),
    [
      "오늘만 무료 배송이에요.",
      "3일 안에 보내요.",
      null,
      "오늘만 무료 배송이에요.",
    ],
  );
});

test("예시 말의 가격은 지금 가격으로 보인다", () => {
  assert.equal(
    withPrice("{가격}이에요. 네, {가격}.", 129_000),
    "129,000원이에요. 네, 129,000원.",
  );
  assert.equal(withPrice("인사예요."), "인사예요.");
});
