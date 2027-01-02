import test from "node:test";
import assert from "node:assert/strict";
import {
  currentLine,
  sampleScript,
  scriptPhotos,
  validScript,
  mouth,
  directions,
  expression,
} from "./presenterScript.ts";

test("T-318-5 3D 사진을 대본 순서로 맞추고 방향 구성이 불완전하면 대표 사진만 쓴다", () => {
  const views = ["앞", "옆", "뒤"];
  assert.deepEqual(scriptPhotos(views), views);
  assert.deepEqual(scriptPhotos(["앞", "뒤", "왼쪽", "오른쪽"]), [
    "앞",
    "오른쪽",
    "뒤",
  ]);
  assert.deepEqual(scriptPhotos(["대표", "세부"]), ["대표"]);
});

test("T-318-3 상품명과 가격으로 기본 대사를 만들고 빈 대사와 길이 초과를 거절한다", () => {
  const lines = sampleScript({ name: "여름 의자", price: 109000 });
  assert.deepEqual(
    lines.map((x) => x.direction),
    directions,
  );
  assert.match(lines[0].text, /여름 의자/);
  assert.match(lines[2].text, /109,000원/);
  assert.ok(validScript(lines));
  for (const text of ["    ", "가".repeat(81), "안녕하세요\n다음"]) {
    lines[1].text = text;
    assert.equal(validScript(lines), false);
  }
});
test("T-318-3 승인한 순서가 바뀌어도 각 음성의 실제 시작 시각에 상품 방향과 자막을 함께 바꾼다", () => {
  const starts = [0.12, 3.819, 5.1];
  const lines = sampleScript({ name: "소파", price: 140000 }).reverse();
  assert.deepEqual(
    [0, 3.81, 3.819, 5.099, 5.1, 9].map(
      (t) => lines[currentLine(starts, t)].direction,
    ),
    ["후면", "후면", "측면", "측면", "정면", "정면"],
  );
});
test("T-318-3 긴 이름은 그대로 화면에 두고 대사 길이와 제어 문자를 검사한다", () => {
  const lines = sampleScript({ name: "소파".repeat(60), price: 50000 });
  assert.ok(validScript(lines));
  for (const text of ["앞\t뒤", "정\u200d면", "후\u00a0면"]) {
    lines[0].text = text;
    assert.equal(validScript(lines), false);
  }
});
test("T-318-3 무음과 발화 밖에서는 입을 닫고 실제 음량을 따라 움직인다", () => {
  const samples = new Float32Array([0, 0, 0.04, -0.04, 1, -1]);
  assert.equal(mouth(samples, 60, -1), 0);
  assert.equal(mouth(samples, 60, 0), 0);
  assert.ok(mouth(samples, 60, 2 / 60) > 0 && mouth(samples, 60, 2 / 60) < 1);
  assert.equal(mouth(samples, 60, 4 / 60), 1);
  assert.equal(mouth(samples, 60, 1), 0);
});

test("T-318-8 대사의 끝맺음에 맞춰 표정을 고른다", () => {
  assert.equal(expression("옆면도 볼까요? "), "question");
  assert.equal(expression("반가워요!"), "smile");
  assert.equal(expression("감사합니다."), "smile");
  assert.equal(expression("가격은 12,000원입니다."), "calm");
});
