import assert from "node:assert/strict";
import test from "node:test";
import { readPreferences } from "./chatPreferences.ts";

const initial = { enabled: false, side: "left", size: "medium", opacity: 65 };

test("T-350-1 처음 열거나 저장소가 차단되면 기본 채팅 패널로 시작한다", () => {
  assert.deepEqual(
    readPreferences(() => null),
    initial,
  );
  assert.deepEqual(
    readPreferences(() => {
      throw new Error("저장소 접근 차단");
    }),
    initial,
  );
});

test("T-350-1 깨진 JSON과 객체가 아닌 값은 무시한다", () => {
  for (const raw of ["{", "null", "[]", "true", "42", '"right"']) {
    assert.deepEqual(
      readPreferences(() => raw),
      initial,
    );
  }
});

test("T-350-1 화면 채팅의 양쪽 위치, 글자 크기와 배경의 양 끝 값을 복원한다", () => {
  for (const saved of [
    { enabled: true, side: "right", size: "large", opacity: 0 },
    { enabled: false, side: "left", size: "small", opacity: 100 },
    { enabled: true, side: "right", size: "medium", opacity: 35 },
  ]) {
    assert.deepEqual(
      readPreferences(() => JSON.stringify(saved)),
      saved,
    );
  }
});

test("T-350-1 잘못된 항목만 기본값으로 되돌리고 모르는 필드는 버린다", () => {
  for (const opacity of [-1, 101, "50", null]) {
    const raw = JSON.stringify({
      enabled: true,
      side: "center",
      size: "large",
      opacity,
      draft: "임시 글",
    });
    assert.deepEqual(
      readPreferences(() => raw),
      { ...initial, enabled: true, size: "large" },
    );
  }
  assert.deepEqual(
    readPreferences(
      () => '{"enabled":"true","side":"right","size":"huge","opacity":0}',
    ),
    { ...initial, side: "right", opacity: 0 },
  );
});
