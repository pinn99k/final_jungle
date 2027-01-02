import assert from "node:assert/strict";
import test from "node:test";
import { liveChapters } from "./liveChapters.ts";

test("T-373-4 같은 주제를 다시 말하면 시각을 모으고 다른 상품의 설명은 분리한다", () => {
  const chapters = liveChapters([
    { productId: 2, topic: "소재", offsetMs: 300000 },
    { productId: 2, topic: "사이즈", offsetMs: 132000 },
    { productId: 1, topic: "소재", offsetMs: 121000 },
    { productId: 2, topic: "소재", offsetMs: 128000 },
    { productId: 2, topic: "소재", offsetMs: 128000 },
  ]);
  assert.deepEqual(chapters.get(2)?.get("상품 특징"), [128000, 300000]);
  assert.deepEqual(chapters.get(1)?.get("상품 특징"), [121000]);
  assert.deepEqual(chapters.get(2)?.get("구성·규격"), [132000]);
});

test("T-439-1 세부 주제 27개는 시청자에게 다섯 주제로 보인다", () => {
  const categories = {
    "가격·혜택": ["가격·할인"],
    "구성·규격": [
      "구성품·수량",
      "크기·길이·두께",
      "무게",
      "용량·수납",
      "사이즈",
    ],
    "상품 특징": [
      "색상",
      "소재·성분",
      "모양·구조",
      "촉감·착용감",
      "맛·향·식감",
      "소리·소음",
      "밀폐·방수",
      "보온·가열·온도",
      "고정·미끄럼·잠금",
      "튼튼함·하중",
      "조절·자동 기능",
      "성능·효과",
      "연결·호환",
      "기타 특징",
    ],
    "사용·관리": [
      "사용법·사용량",
      "세척·세탁·관리",
      "보관·접기·휴대",
      "설치·분리",
      "배터리·충전·전원",
      "주의사항·안전",
    ],
    "배송·교환": ["배송·교환·환불"],
  };
  for (const [category, topics] of Object.entries(categories)) {
    for (const topic of topics) {
      const result = liveChapters([{ productId: 1, topic, offsetMs: 0 }]);
      assert.deepEqual([...result.get(1)!.keys()], [category], topic);
    }
  }
});

test("T-439-1 같은 상품과 주제에서 마지막으로 표시한 시각부터 60초까지 묶는다", () => {
  const marks = [
    { productId: 1, topic: "크기·길이·두께", offsetMs: 60_001 },
    { productId: 1, topic: "무게", offsetMs: 0 },
    { productId: 1, topic: "구성품·수량", offsetMs: 20_000 },
    { productId: 1, topic: "색상", offsetMs: 20_000 },
    { productId: 2, topic: "무게", offsetMs: 20_000 },
    { productId: 1, topic: "사이즈", offsetMs: 60_000 },
    { productId: 1, topic: "무게", offsetMs: 120_001 },
    { productId: 1, topic: "무게", offsetMs: 120_002 },
  ];
  const original = structuredClone(marks);
  const chapters = liveChapters(marks);
  assert.deepEqual(
    [...chapters.get(1)!],
    [
      ["구성·규격", [0, 60_001, 120_002]],
      ["상품 특징", [20_000]],
    ],
  );
  assert.deepEqual(chapters.get(2)?.get("구성·규격"), [20_000]);
  assert.deepEqual(marks, original);
});

test("T-439-3 펼친 상품만 세부 이름과 묶기 전의 시각을 모두 고를 수 있다", () => {
  const marks = [
    { productId: 1, topic: "무게", offsetMs: 60_347 },
    { productId: 2, topic: "색상", offsetMs: 3_000 },
    { productId: 1, topic: "구성품·수량", offsetMs: 347 },
    { productId: 1, topic: "무게", offsetMs: 347 },
    { productId: 1, topic: "무게", offsetMs: 347 },
    { productId: 2, topic: "성능·효과", offsetMs: 4_000 },
    { productId: 1, topic: "소개 시작", offsetMs: 0 },
  ];
  const original = structuredClone(marks);
  const chapters = liveChapters(marks, new Set([1]));
  assert.deepEqual(
    [...chapters.get(1)!],
    [
      ["상품 소개", [0]],
      ["구성품·수량", [347]],
      ["무게", [347, 60_347]],
    ],
  );
  assert.deepEqual([...chapters.get(2)!], [["상품 특징", [3_000]]]);
  assert.deepEqual(liveChapters(marks).get(1)?.get("구성·규격"), [347]);
  assert.deepEqual(marks, original);
});

test("T-439-1 이전 소개 시작과 재소개는 60초 안에도 각각 선택한다", () => {
  const chapters = liveChapters([
    { productId: 1, topic: "소개 시작", offsetMs: 0 },
    { productId: 1, topic: "상품 소개", offsetMs: 0 },
    { productId: 1, topic: "상품 소개", offsetMs: 15_000 },
    { productId: 1, topic: "가격·할인", offsetMs: 18_000 },
  ]);
  assert.deepEqual(
    [...chapters.get(1)!],
    [
      ["상품 소개", [0, 15_000]],
      ["가격·혜택", [18_000]],
    ],
  );
});
