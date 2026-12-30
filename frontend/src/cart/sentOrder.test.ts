import assert from "node:assert/strict";
import { beforeEach, test } from "node:test";
import type * as Module from "./sentOrder.ts";

const saved = new Map<string, string>();
Object.defineProperty(globalThis, "sessionStorage", {
  value: {
    getItem: (key: string) => saved.get(key) ?? null,
    setItem: (key: string, value: string) => void saved.set(key, value),
  },
  configurable: true,
});
beforeEach(() => saved.clear());

let opened = 0;
/** 화면을 새로 연다. 탭의 저장소만 남고 메모리는 비워진다. */
const open = (): Promise<typeof Module> =>
  import(`./sentOrder.ts?${opened++}`) as Promise<typeof Module>;

const order = (requestId: string, buyerId = 1): Module.SentOrder => ({
  requestId,
  buyerId,
  items: [{ optionId: 2, broadcastId: null, quantity: 1, unitPrice: 9000 }],
});

test("T-205-27 새로 고쳐도 답을 보지 못한 주문을 같은 번호와 같은 것으로 다시 묻는다", async () => {
  const before = await open();
  before.keepSent(order("a"));

  const after = await open();
  assert.deepEqual(after.keptSent(1), order("a"));

  after.dropSent(order("a"));
  assert.equal(after.keptSent(1), undefined);
  assert.equal((await open()).keptSent(1), undefined, "답을 봤으면 잊는다");
});

test("T-205-27 다른 계정이 보낸 주문은 묻지 않고, 그 사람이 돌아오면 묻는다", async () => {
  const { keepSent, dropSent, keptSent } = await open();
  keepSent(order("a", 1));
  assert.equal(keptSent(2), undefined);

  keepSent(order("b", 2));
  dropSent(order("b", 2));
  assert.equal(keptSent(1)?.requestId, "a");
});

test("T-205-27 저장소가 막히거나 깨졌어도 멈추지 않는다", async (t) => {
  t.mock.method(console, "warn", () => {});
  saved.set("cartOrders", "{");
  const { keepSent, keptSent } = await open();
  assert.equal(keptSent(1), undefined);

  t.mock.method(sessionStorage, "setItem", () => {
    throw new Error("꽉 참");
  });
  keepSent(order("a"));
  assert.equal(keptSent(1)?.requestId, "a", "떠났다 온 것은 안다");
});

test("T-205-27 주문됐는지 모르는 것을 '주문하지 않았다'고 여기지 않는다", async () => {
  const { stateOf } = await open();
  const failed = (code: string, again = false) =>
    stateOf({ status: "error", code, again });

  assert.equal(stateOf(undefined), "unsure", "새로 고쳐 답을 잊었다");
  assert.equal(stateOf({ status: "pending" }), "sending");
  assert.equal(stateOf({ status: "success" }), "known");
  assert.equal(failed("NETWORK"), "unsure");
  assert.equal(failed("BAD_RESPONSE"), "unsure");
  assert.equal(failed("CART_CHANGED", true), "known");
  // 처음 보낼 때 막혔으면 주문되지 않은 것을 안다. 다시 묻다가 막히면 앞의 것이 됐는지 모른다.
  for (const code of ["UNAUTHORIZED", "FORBIDDEN"]) {
    assert.equal(failed(code), "known");
    assert.equal(failed(code, true), "unsure");
  }
});
