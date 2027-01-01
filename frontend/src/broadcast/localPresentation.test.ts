import test from "node:test";
import assert from "node:assert/strict";
import { stageProduct } from "./localPresentation.ts";

test("T-319-10 방송에 쓴 모델과 현재 대사만 공유하고 같은 장면에서는 다시 알리지 않는다", () => {
  const mesh = {} as Parameters<typeof stageProduct>[1];
  const item = stageProduct("소파", mesh);
  assert.equal(item.mesh, mesh);
  const heard: unknown[] = [];
  const stop = item.subscribe(() => heard.push(item.current()));
  const clip = {
    direction: "후면",
    text: "뒷모습입니다.",
    audio: "음성",
  } as const;
  item.present(clip);
  item.present(clip);
  item.present({ direction: "후면", text: "등받이도 보세요." });
  stop();
  item.present({ direction: "정면", text: "앞입니다." });
  assert.deepEqual(heard, [
    { direction: "후면", text: "뒷모습입니다." },
    { direction: "후면", text: "등받이도 보세요." },
  ]);
  assert.equal(item.current()?.direction, "정면");
});
