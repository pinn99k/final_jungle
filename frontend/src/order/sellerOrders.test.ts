import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createServer, type ViteDevServer } from "vite";
import type { SellerOrder } from "../api/sellerOrders";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
const order: SellerOrder = {
  id: 17,
  orderedAt: "2026-12-31T01:00:00Z",
  status: "NEW",
  subtotal: 6000,
  canceledAmount: 2000,
  preparedAt: null,
  shippedAt: null,
  carrier: null,
  trackingNumber: null,
  items: [
    {
      id: 4,
      name: "면 양말",
      optionName: "흰색",
      quantity: 3,
      canceledQuantity: 1,
      unitPrice: 2000,
    },
  ],
};
let vite: ViteDevServer;
type Api = (path: string, init: RequestInit) => unknown;
let render: (
  t: TestContext,
  role: "COMPANY" | "BUYER",
  api: Api,
) => Promise<void>;

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    HTMLElement: window.HTMLElement,
    HTMLInputElement: window.HTMLInputElement,
    sessionStorage: window.sessionStorage,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  // 입력 이벤트 감지가 브라우저 환경에서 초기화되도록 창을 만든 뒤에 읽는다.
  const { createRoot } = await import("react-dom/client");
  const { createMemoryRouter, RouterProvider } = await import("react-router");
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const { queryClient } = await vite.ssrLoadModule("/src/api/queries.ts");
  const { MemberProvider } = await vite.ssrLoadModule("/src/auth/member.tsx");
  const { SellerOrdersPage } = await vite.ssrLoadModule(
    "/src/pages/SellerOrdersPage.tsx",
  );
  const { OrdersPage } = await vite.ssrLoadModule("/src/pages/OrdersPage.tsx");
  render = async (t, role, api) => {
    window.document.cookie = "XSRF-TOKEN=first";
    t.mock.method(
      globalThis,
      "fetch",
      async (path: string, init: RequestInit) => {
        const data =
          path === "/api/auth/me"
            ? { id: 33, role, nickname: "시험" }
            : api(path, init);
        return Response.json({ success: true, data, error: null });
      },
    );
    const router = createMemoryRouter([
      {
        path: "/",
        element: h(role === "COMPANY" ? SellerOrdersPage : OrdersPage),
      },
    ]);
    const root = createRoot(main);
    t.after(async () => {
      await act(() => root.unmount());
      router.dispose();
      queryClient.clear();
    });
    await act(async () =>
      root.render(
        h(
          QueryClientProvider,
          { client: queryClient },
          h(MemberProvider, null, h(RouterProvider, { router })),
        ),
      ),
    );
    await settle();
  };
});

after(async () => {
  await vite?.close();
  window.close();
});
const settle = () =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, 60)));
async function press(label: string) {
  const button = [...main.querySelectorAll("button")].find(
    (b) => b.textContent === label && !b.disabled,
  );
  assert.ok(button, label + " 버튼이 없습니다. " + main.textContent);
  await act(async () => button.click());
  await settle();
}

test("T-361-2 기업 계정이 바뀌면 읽던 주문을 숨긴다", async (t) => {
  await render(t, "COMPANY", () => ({ orders: [order], nextBefore: null }));
  assert.match(main.textContent!, /면 양말/);
  await act(async () =>
    window.dispatchEvent(
      new window.StorageEvent("storage", { key: "tcomuse-auth-changed" }),
    ),
  );
  assert.doesNotMatch(main.textContent!, /면 양말/);
  assert.match(main.textContent!, /계정이 바뀌었어요/);
});

test("T-361-8 준비 뒤 취소분을 빼고 송장을 확인한 다음 한 번만 보낸다", async (t) => {
  let current = order;
  const parcels: unknown[] = [];
  await render(t, "COMPANY", (path, init) => {
    if (path.endsWith("/prepare"))
      return (current = { ...order, status: "PREPARING" });
    if (path.endsWith("/shipment")) {
      const parcel = JSON.parse(String(init.body));
      parcels.push(parcel);
      return (current = {
        ...current,
        status: "SHIPPED",
        carrier: parcel.carrier,
        trackingNumber: parcel.trackingNumber,
      });
    }
    return {
      orders: path.endsWith("status=" + current.status) ? [current] : [],
      nextBefore: null,
    };
  });
  await press("배송 준비하기");
  await press("보낼 것");
  const inputs = main.querySelectorAll("input");
  const enter = async (index: number, value: string) => {
    await act(async () => {
      Object.getOwnPropertyDescriptor(
        window.HTMLInputElement.prototype,
        "value",
      )!.set!.call(inputs[index], value);
      inputs[index].dispatchEvent(new window.Event("input", { bubbles: true }));
    });
  };
  await enter(0, "살구택배");
  await enter(1, "123");
  await press("송장 확인");
  assert.match(main.textContent!, /6~40자/);
  await enter(1, "0012345678");
  await press("송장 확인");
  assert.equal(parcels.length, 0);
  assert.match(main.textContent!, /바꿀 수 없어요/);
  current = {
    ...current,
    items: [{ ...order.items[0], canceledQuantity: 2 }],
    canceledAmount: 4000,
  };
  await press("새로 고침");
  assert.match(main.textContent!, /수량이 바뀌었어요/);
  await press("송장 확인");
  await press("발송 등록");
  assert.deepEqual(parcels, [
    {
      carrier: "살구택배",
      trackingNumber: "0012345678",
      items: [{ orderItemId: 4, quantity: 1 }],
    },
  ]);
  await press("보낸 것");
  assert.match(main.textContent!, /0012345678/);
});

test("T-361-8 발송된 품목은 취소 선택에서 빠지고 모두 보내도 취소된 주문으로 표시하지 않는다", async (t) => {
  const item = {
    ...order.items[0],
    productId: 1,
    imageUrl: "/1",
    broadcast: null,
    canceledQuantity: 0,
    shipping: {
      status: "SHIPPED",
      carrier: "살구택배",
      trackingNumber: "0012345678",
    },
  };
  const first = {
    ...order,
    totalAmount: 6000,
    canceledAmount: 0,
    refundingAmount: 0,
    canceledAt: null,
    items: [item],
  };
  const second = {
    ...first,
    id: 18,
    items: [
      item,
      {
        ...item,
        id: 5,
        name: "보내기 전 상품",
        shipping: { status: "PREPARING" },
      },
    ],
  };
  await render(t, "BUYER", () => ({
    orders: [first, second],
    nextBefore: null,
  }));
  const [sent, mixed] = main.querySelectorAll("article");
  assert.match(sent.textContent!, /배송 중.*0012345678/);
  assert.doesNotMatch(sent.textContent!, /취소했어요|주문 취소/);
  assert.match(mixed.textContent!, /준비 중/);
  assert.match(mixed.textContent!, /주문 취소/);
  const dialog = mixed.querySelector("dialog")!;
  assert.doesNotMatch(dialog.textContent!, /면 양말/);
  assert.match(dialog.textContent!, /보내기 전 상품/);
});

test("T-361-9 같은 주문의 첫 상품에서만 송장을 복사하고 나머지는 묶음으로 안내한다", async (t) => {
  const shipped = (id: number, carrier: string, trackingNumber: string) => ({
    ...order.items[0],
    id,
    productId: id,
    imageUrl: "/1",
    broadcast: null,
    canceledQuantity: 0,
    shipping: { status: "SHIPPED", carrier, trackingNumber },
  });
  const first = {
    ...order,
    totalAmount: 24000,
    canceledAmount: 0,
    refundingAmount: 0,
    canceledAt: null,
    items: [
      shipped(1, "살구택배", "001234"),
      shipped(2, "다른택배", "001234"),
      shipped(3, "살구택배", "001234"),
      shipped(4, "살구택배", "002345"),
    ],
  };
  await render(t, "BUYER", () => ({
    orders: [
      first,
      { ...first, id: 18, totalAmount: 6000, items: [first.items[0]] },
    ],
    nextBefore: null,
  }));
  const [card, other] = main.querySelectorAll("article");
  const buttons = 'button[aria-label$="송장번호 복사"]';
  const rows = card.querySelectorAll("ul > li");
  assert.equal(card.querySelectorAll(buttons).length, 3);
  assert.equal(
    card.querySelectorAll('button[aria-label="주문번호 복사"]').length,
    1,
  );
  assert.equal(card.textContent!.split("001234").length - 1, 2);
  assert.match(rows[0].textContent!, /배송 중.*묶음 1.*살구택배.*001234/);
  assert.match(rows[1].textContent!, /다른택배.*001234/);
  assert.match(rows[2].textContent!, /묶음 1.*함께/);
  assert.doesNotMatch(rows[2].textContent!, /001234|송장번호/);
  assert.equal(rows[2].querySelector(buttons), null);
  assert.match(rows[3].textContent!, /살구택배.*002345/);
  assert.equal(other.querySelectorAll(buttons).length, 1);
  assert.equal(other.textContent!.split("001234").length - 1, 1);
});

test("T-361-8 취소 창을 연 뒤 일부가 발송되면 다른 상품으로 선택을 넘기지 않는다", async (t) => {
  const item = {
    ...order.items[0],
    productId: 1,
    imageUrl: "/1",
    broadcast: null,
    canceledQuantity: 0,
    shipping: { status: "PREPARING", carrier: null, trackingNumber: null },
  };
  let shipped = false;
  await render(t, "BUYER", () => ({
    orders: [
      {
        ...order,
        totalAmount: 12000,
        canceledAmount: 0,
        refundingAmount: 0,
        canceledAt: null,
        items: [
          shipped
            ? {
                ...item,
                shipping: {
                  status: "SHIPPED",
                  carrier: "살구택배",
                  trackingNumber: "123456",
                },
              }
            : item,
          { ...item, id: 5, name: "남은 상품" },
        ],
      },
    ],
    nextBefore: null,
  }));
  const dialog = main.querySelector("dialog")!;
  dialog.setAttribute("open", "");
  shipped = true;
  await act(async () => {
    window.dispatchEvent(new window.Event("visibilitychange"));
  });
  await settle();
  assert.match(main.textContent!, /배송 중/);
  assert.ok(main.querySelector("dialog"));
  assert.equal(main.querySelectorAll("dialog[open]").length, 0);
});
