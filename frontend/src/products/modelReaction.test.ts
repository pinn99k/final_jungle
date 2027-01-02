import assert from "node:assert/strict";
import { test } from "node:test";
import { directionFor, reportGesture } from "./modelReaction.ts";
import { initialView } from "./modelView.ts";

test("T-320-4 정면을 지나거나 반대로 돌려도 가장 가까운 방향을 고른다", () => {
  assert.deepEqual([0, 44, 45, 135, 225, 315, -90, 450].map(directionFor), [
    "MODEL_FRONT",
    "MODEL_FRONT",
    "MODEL_RIGHT",
    "MODEL_BACK",
    "MODEL_LEFT",
    "MODEL_FRONT",
    "MODEL_LEFT",
    "MODEL_RIGHT",
  ]);
});

test("T-320-4 옮기기, 축소와 처음 각도는 제외하고 회전과 확대를 구분한다", () => {
  const start = initialView(90);
  const seen: string[] = [];
  const send = (type: string) => seen.push(type);
  reportGesture(start, start, send);
  reportGesture({ ...start, zoom: 2 }, start, send);
  reportGesture(start, { ...start, x: 0.2, pitch: 10 }, send);
  assert.deepEqual(seen, []);
  reportGesture(start, { ...start, yaw: 195 }, send);
  reportGesture(start, { ...start, zoom: 2 }, send);
  reportGesture({ ...start, detail: 1.5 }, { ...start, detail: 2 }, send);
  assert.deepEqual(seen, ["MODEL_BACK", "MODEL_ZOOM", "MODEL_ZOOM"]);
});
