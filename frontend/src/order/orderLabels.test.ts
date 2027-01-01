import { test } from "node:test";
import assert from "node:assert/strict";
import { remaining, trackingLabels } from "./orderLabels.ts";
import type { MyOrderItem } from "../api/orders";
test("T-449-1 마감까지 남은 초와 앞자리 0을 포함한 실제 송장만 표시한다", () => {
  const until = new Date(61001).toISOString();
  assert.equal(remaining(until, 0), "01:02");
  assert.equal(remaining(until, 61000), "00:01");
  assert.equal(remaining(until, 62000), "00:00");
  const base = {
    id: 1,
    productId: 1,
    name: "모자",
    optionName: null,
    imageUrl: "",
    unitPrice: 9000,
    quantity: 1,
    canceledQuantity: 0,
    broadcast: null,
  } satisfies Omit<MyOrderItem, "shipping">;
  const row = {
    ...base,
    shipping: {
      status: "SHIPPED",
      trackingNumber: "000123",
      carrier: "택배사",
    },
  } satisfies MyOrderItem;
  assert.deepEqual(trackingLabels([row]), [
    { carrier: "택배사", code: "000123", itemIds: [1] },
  ]);
  assert.deepEqual(
    trackingLabels([
      { ...row, shipping: { ...row.shipping, status: "PENDING" } },
      {
        ...base,
        shipping: { status: "PREPARING", carrier: null, trackingNumber: null },
      } satisfies MyOrderItem,
    ]),
    [],
  );
  assert.deepEqual(
    trackingLabels([base, row, { ...row, id: 2 }, { ...base, shipping: null }]),
    [{ carrier: "택배사", code: "000123", itemIds: [1, 2] }],
  );
});
