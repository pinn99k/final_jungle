import assert from "node:assert/strict";
import test from "node:test";
import { aiModelUrl } from "./aiModel.ts";

const ai = { id: 13, status: "LIVE", aiHosted: true } as const;
const product = { imageUrl: "/api/products/images/ab12?model=1" };

test("T-319-12 뒤늦게 들어와도 AI 라이브와 해당 상품에 맞는 주소만 연다", () => {
  assert.equal(
    aiModelUrl(ai, product),
    "/api/products/images/ab12?format=glb&broadcastId=13",
  );
  assert.equal(
    aiModelUrl({ ...ai, id: 14 }, product),
    "/api/products/images/ab12?format=glb&broadcastId=14",
  );
  assert.equal(aiModelUrl(ai), undefined);
  assert.equal(
    aiModelUrl(ai, { imageUrl: "/api/products/images/ab12" }),
    undefined,
  );
  assert.equal(
    aiModelUrl(ai, { imageUrl: "https://example.org/abc?model=1" }),
    undefined,
  );
});

test("T-319-12 같은 상품도 일반 방송, 대기 중, 종료 후에는 열지 않는다", () => {
  assert.equal(aiModelUrl({ ...ai, aiHosted: false }, product), undefined);
  assert.equal(aiModelUrl({ ...ai, status: "SCHEDULED" }, product), undefined);
  assert.equal(aiModelUrl({ ...ai, status: "ENDED" }, product), undefined);
});
