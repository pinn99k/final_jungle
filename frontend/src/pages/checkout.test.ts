import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createMemoryRouter, Outlet, RouterProvider } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Address, AddressInput } from "../api/addresses";
import type { Member } from "../api/auth";
import type * as Queries from "../api/queries";
import type { BroadcastProduct } from "../api/broadcasts";
import type { CartItem } from "../api/cart";
import type * as Checkouts from "../cart/checkout";
import type * as SentOrders from "../cart/sentOrder";
import type * as SessionSync from "../auth/sessionSync";
import type { useOrder as UseOrder } from "../order/useOrder";

// 같은 브라우저의 탭 두 개를 흉내 낸다. 이 화면이 탭 A이고, 탭 B가 하는 일은 가짜 서버의 값을 바꾸는 것이다.

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
const jimin: Member = {
  id: 2,
  email: "buyer@example.com",
  nickname: "지민",
  role: "BUYER",
};
const hajun: Member = { ...jimin, id: 5, nickname: "하준" };

const HOME: Address = {
  id: 5,
  recipient: "가짜집",
  phone: "01000000000",
  zonecode: "00000",
  address: "시험시 가짜로 1",
  detail: "101호",
  isDefault: true,
  version: 1,
};
const WORK: Address = {
  ...HOME,
  id: 6,
  recipient: "가짜회사",
  address: "시험시 가짜로 2",
  isDefault: false,
};
const KNIT: CartItem = {
  optionId: 1,
  productId: 1,
  name: "소프트 니트",
  optionName: null,
  imageUrl: "/a.svg",
  price: 39_000,
  stock: 5,
  quantity: 1,
  broadcast: null,
};
const PADDING: BroadcastProduct = {
  id: 9,
  name: "숏 패딩",
  imageUrl: "/b.svg",
  price: 39_000,
  material: null,
  care: null,
  sizeGuide: null,
  introduced: true,
  options: [{ id: 90, color: null, size: null, stock: 5 }],
};

/** 보낸 것. 주문과 배송지 고치기의 몸이다. */
type Body = AddressInput & {
  version: number;
  delivery: { addressId: number; version: number };
  items: { quantity: number; unitPrice: number }[];
};
type Sent = { method: string; path: string; body: Body; key: string | null };
type Screen = () => null;
/** 서버의 값. 다른 탭에서 바꾼 것은 여기를 고친다. */
const server = {
  member: jimin as Member | null,
  addresses: [] as Address[],
  cart: [] as CartItem[],
  /** 다음 주문에 줄 답. 없으면 받는다. */
  orderAnswers: [] as ({ code: string } | "lost")[],
};
let sent: Sent[] = [];
const orders = () => sent.filter(({ path }) => path === "/api/orders");

let vite: ViteDevServer;
let checkouts: typeof Checkouts;
let sentOrders: typeof SentOrders;
let sessionSync: typeof SessionSync;
let show: (t: TestContext, path: string) => Promise<void>;

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    sessionStorage: window.sessionStorage,
    HTMLElement: window.HTMLElement,
    HTMLInputElement: window.HTMLInputElement,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  // JSDOM에는 dialog를 여는 함수가 없다.
  window.HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  window.HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  // 창을 만든 뒤에 불러야 React가 입력 이벤트를 듣는다.
  const { createRoot } = await import("react-dom/client");
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
  const load = async <T>(path: string) => (await vite.ssrLoadModule(path)) as T;
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const { queryClient } = await load<typeof Queries>("/src/api/queries.ts");
  const { MemberProvider } = await load<Record<string, Screen>>(
    "/src/auth/member.tsx",
  );
  const { CartPage } = await load<Record<string, Screen>>(
    "/src/pages/CartPage.tsx",
  );
  const { CheckoutPage } = await load<Record<string, Screen>>(
    "/src/pages/CheckoutPage.tsx",
  );
  const { AddressBook } = await load<Record<string, Screen>>(
    "/src/address/AddressBook.tsx",
  );
  const { OrderSheet } = await load<Record<string, Screen>>(
    "/src/order/OrderSheet.tsx",
  );
  const { useOrder } = await load<{ useOrder: typeof UseOrder }>(
    "/src/order/useOrder.ts",
  );
  checkouts = await load("/src/cart/checkout.ts");
  sentOrders = await load("/src/cart/sentOrder.ts");
  sessionSync = await load("/src/auth/sessionSync.ts");

  /** 방송 화면에서 사는 창만 남긴 것. */
  const Shop = () => {
    const order = useOrder(3, [PADDING], false);
    return h(
      "div",
      null,
      h("button", { onClick: () => order.open(PADDING) }, "구매"),
      order.sheet &&
        h(OrderSheet, {
          ...order.sheet,
          seller: "살구",
          onChoose: order.choose,
          onChooseAddress: order.chooseAddress,
          onConfirm: order.confirm,
          onLeave: order.keep,
          onReload: order.reload,
          onClose: order.close,
        }),
    );
  };

  show = async (t, path) => {
    window.document.cookie = "XSRF-TOKEN=jimin1";
    sent = [];
    t.mock.method(console, "warn", () => {});
    t.mock.method(
      globalThis,
      "fetch",
      async (url: string, init: RequestInit = {}) => {
        const method = init.method ?? "GET";
        const body = init.body ? JSON.parse(String(init.body)) : undefined;
        if (method !== "GET") {
          const key = new Headers(init.headers).get("Idempotency-Key");
          sent.push({ method, path: url, body, key });
        }
        const ok = (data: unknown) =>
          Response.json({ success: true, data, error: null });
        const fail = (code: string, status = 409) =>
          Response.json(
            { success: false, data: null, error: { code, message: "막힘" } },
            { status },
          );
        if (!server.member) return fail("UNAUTHORIZED", 401);
        if (url === "/api/auth/me") return ok(server.member);
        if (url === "/api/cart") return ok({ items: server.cart });
        if (url === "/api/addresses" && method === "GET") {
          return ok(server.addresses);
        }
        if (url === "/api/addresses") {
          const made = { ...body, id: 8, version: 1 };
          server.addresses = [...server.addresses, made];
          return ok(made);
        }
        const id = /^\/api\/addresses\/(\d+)$/.exec(url)?.[1];
        if (id && method === "PUT") {
          const now = server.addresses.find((a) => a.id === Number(id))!;
          if (now.version !== body.version) return fail("ADDRESS_CHANGED");
          const next = { ...body, id: now.id, version: now.version + 1 };
          server.addresses = server.addresses.map((a) =>
            a === now ? next : a,
          );
          return ok(next);
        }
        const gone = /^\/api\/addresses\/(\d+)\?version=(\d+)$/.exec(url);
        if (gone && method === "DELETE") {
          const [, at, version] = gone.map(Number);
          const now = server.addresses.find((a) => a.id === at);
          if (now && now.version !== version) return fail("ADDRESS_CHANGED");
          server.addresses = server.addresses.filter((a) => a !== now);
          return ok(null);
        }
        if (url === "/api/orders") {
          const answer = server.orderAnswers.shift();
          if (answer === "lost") throw new TypeError("fetch failed");
          if (answer) return fail(answer.code);
          const seen = server.addresses.find(
            (a) => a.id === body.delivery.addressId,
          );
          if (seen?.version !== body.delivery.version) {
            return fail("ADDRESS_CHANGED");
          }
          return ok({
            orderId: 1,
            totalAmount: 39_000,
            orderedAt: "2027-01-01T00:00:00Z",
          });
        }
        throw new Error(`모르는 주소: ${url}`);
      },
    );
    const router = createMemoryRouter(
      [
        {
          element: h(Outlet),
          children: [
            { path: "/cart", element: h(CartPage) },
            { path: "/checkout", element: h(CheckoutPage) },
            {
              path: "/me",
              element: h(AddressBook, {
                memberId: jimin.id,
                onFailure: () => {},
              }),
            },
            { path: "/broadcasts/3", element: h(Shop) },
          ],
        },
      ],
      { initialEntries: [path] },
    );
    const root = createRoot(main);
    t.after(async () => {
      await act(() => root.unmount());
      queryClient.clear();
      checkouts.dropCheckout();
      window.sessionStorage.clear();
      for (let kept; (kept = sentOrders.keptSent(jimin.id));) {
        sentOrders.dropSent(kept);
      }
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

const settle = (ms = 100) =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, ms)));
const buttons = (label: RegExp) =>
  [...main.querySelectorAll("button")].filter(({ textContent }) =>
    label.test(textContent!),
  );
const press = async (label: RegExp) => {
  // 화면이 바뀐 뒤 0.5초 안에 누른 것은 useDoublePress가 막는다.
  await settle(600);
  const button = buttons(label).find(({ disabled }) => !disabled);
  assert.ok(button, `${label} 버튼이 없음: ${main.textContent}`);
  await act(async () => button.click());
  await settle();
};
/** 가려졌던 탭으로 돌아온다. 장바구니와 배송지를 다시 묻는다. */
const comeBack = async () => {
  await act(async () =>
    window.dispatchEvent(new window.Event("visibilitychange")),
  );
  await settle();
};
const write = async (name: string, value: string) => {
  const input = main.querySelector<HTMLInputElement>(`input[name=${name}]`)!;
  const set = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    "value",
  )!.set!;
  await act(async () => {
    set.call(input, value);
    input.dispatchEvent(new window.Event("input", { bubbles: true }));
  });
};
const text = () => main.textContent!;
const PAY = /1가지 39,000원 결제하기/;

/** 장바구니의 니트를 골라 주문서에 온 탭. */
async function checkout(t: TestContext, ...addresses: Address[]) {
  server.member = jimin;
  server.addresses = addresses.length ? addresses : [HOME, WORK];
  server.cart = [KNIT];
  server.orderAnswers = [];
  checkouts.keepCheckout({
    buyerId: jimin.id,
    items: [{ optionId: 1, quantity: 1, price: 39_000 }],
  });
  await show(t, "/checkout");
}
const editedHome = { ...HOME, address: "시험시 새길 9", version: 2 };

test("T-459-16 다른 탭에서 고친 배송지로는 주문되지 않고, 바뀐 주소를 본 뒤 다시 눌러야 한다", async (t) => {
  await checkout(t);
  server.addresses = [editedHome, WORK];
  await press(PAY);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 1 });
  assert.match(text(), /주문하지 않았어요. 배송지가 바뀌었으니/);
  assert.match(text(), /시험시 새길 9/);
  assert.equal(orders().length, 1);
  assert.equal(buttons(PAY).length, 0);

  await press(/이 주소 확인/);
  await press(PAY);
  assert.deepEqual(orders()[1].body.delivery, { addressId: 5, version: 2 });
  assert.match(text(), /39,000원 결제했어요/);
});

test("T-459-17 고른 배송지가 지워지면 다른 것을 대신 고르지 않는다", async (t) => {
  await checkout(t);
  server.addresses = [{ ...WORK, isDefault: true }];
  await press(PAY);
  assert.match(text(), /고른 배송지가 지워졌어요/);
  assert.ok(buttons(/받는 곳을 골라 주세요/)[0].disabled);
  assert.equal(orders().length, 1);

  await act(async () =>
    main.querySelector<HTMLInputElement>("input[name=delivery]")!.click(),
  );
  await press(PAY);
  assert.deepEqual(orders()[1].body.delivery, { addressId: 6, version: 1 });
});

test("T-459-18 다른 탭에서 기본을 바꾸거나 더해도 고른 배송지는 그대로다", async (t) => {
  await checkout(t);
  server.addresses = [
    { ...HOME, id: 7, recipient: "새곳" },
    { ...WORK, isDefault: false },
    { ...HOME, isDefault: false },
  ];
  await comeBack();
  assert.match(text(), /가짜집/);
  await press(PAY);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 1 });
});

test("T-459-19 눈앞에서 받는 곳의 글이 바뀌면 바로 이어 누른 것은 보내지 않는다", async (t) => {
  await checkout(t);
  await settle(600);
  server.addresses = [editedHome, WORK];
  await comeBack();
  assert.match(text(), /시험시 새길 9/);
  assert.equal(buttons(PAY).length, 0);
  // 확인을 눌러도 바뀐 지 0.5초 안에 이어 누른 것은 보내지 않는다.
  await act(async () => buttons(/이 주소 확인/)[0].click());
  await act(async () => buttons(PAY)[0].click());
  await settle();
  assert.equal(orders().length, 0);
});

test("T-459-20 같은 배송지를 다른 탭에서 먼저 고쳤으면 적던 글을 두고 알린 뒤에만 덮는다", async (t) => {
  await checkout(t);
  await press(/^고치기$/);
  await write("detail", "내가 적은 203호");
  server.addresses = [editedHome, WORK];
  await press(/배송지 저장하기/);
  assert.match(text(), /다른 창에서 먼저 고쳤어요/);
  assert.match(text(), /시험시 새길 9/);
  assert.equal(
    main.querySelector<HTMLInputElement>("input[name=detail]")!.value,
    "내가 적은 203호",
  );
  assert.equal(server.addresses[0].detail, "101호");

  await press(/배송지 저장하기/);
  assert.equal(server.addresses[0].detail, "내가 적은 203호");
});

test("T-459-21 다른 탭에서 다른 계정으로 로그인하면 앞사람의 주소를 숨기고, 숨기기 전에 눌러도 보내지 않는다", async (t) => {
  await checkout(t);
  await settle(600);
  server.member = hajun;
  window.document.cookie = "XSRF-TOKEN=hajun1";
  await act(async () => buttons(PAY)[0].click());
  await settle();
  assert.equal(orders().length, 0);

  await comeBack();
  assert.match(text(), /로그인한 계정이 바뀌었어요/);
  assert.doesNotMatch(text(), /가짜집|시험시|01000000000/);
});

test("T-459-22 다른 탭에서 수량을 바꾸면 알리고, 못 본 수량은 사지 않는다", async (t) => {
  await checkout(t);
  server.cart = [{ ...KNIT, quantity: 2 }];
  server.orderAnswers = [{ code: "CART_CHANGED" }];
  await press(PAY);
  assert.deepEqual(orders()[0].body.items[0].quantity, 1);
  assert.match(text(), /장바구니가 바뀌었어요/);
  assert.match(text(), /가격이나 수량이 달라졌어요/);
  assert.equal(orders().length, 1);

  await press(/1가지 78,000원 결제하기/);
  assert.equal(orders()[1].body.items[0].quantity, 2);
});

test("T-459-23 답을 못 받은 주문은 받는 곳을 바꿀 수 없고, 처음 보낸 것을 같은 번호로 다시 묻는다", async (t) => {
  await checkout(t);
  server.orderAnswers = ["lost"];
  await press(PAY);
  assert.match(text(), /주문됐는지 확인하지 못했어요/);
  assert.equal(buttons(/^고치기$|다른 곳 고르기|배송지 더하기/).length, 0);
  assert.ok(buttons(/앞의 주문을 먼저 확인해 주세요/)[0].disabled);

  server.addresses = [editedHome, WORK];
  await comeBack();
  await press(/다시 시도하기/);
  const [first, again] = orders();
  assert.equal(again.key, first.key);
  assert.deepEqual(again.body, first.body);
});

test("T-459-24 구매 창에서 받는 곳을 바꿔 사고, 답을 못 받으면 처음 보낸 곳으로 다시 묻는다", async (t) => {
  server.member = jimin;
  server.addresses = [HOME, WORK];
  server.cart = [];
  server.orderAnswers = ["lost"];
  await show(t, "/broadcasts/3");
  await press(/^구매$/);
  await press(/다른 곳 고르기/);
  await act(async () =>
    main.querySelectorAll<HTMLInputElement>("input[name=delivery]")[1].click(),
  );
  await press(/39,000원 결제하기/);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 6, version: 1 });
  assert.equal(buttons(/다른 곳 고르기|배송지 더하기/).length, 0);

  server.addresses = [HOME];
  await comeBack();
  await press(/다시 시도하기/);
  assert.equal(orders()[1].key, orders()[0].key);
  assert.deepEqual(orders()[1].body, orders()[0].body);
});

test("T-459-25 주문서에서 로그인이 풀렸다가 다시 들어와도 고른 것이 남고, 탭에는 이름과 주소를 남기지 않는다", async (t) => {
  await checkout(t);
  await press(/다른 곳 고르기/);
  await act(async () =>
    main.querySelectorAll<HTMLInputElement>("input[name=delivery]")[1].click(),
  );
  server.member = null;
  await comeBack();
  assert.match(text(), /다시 로그인해 주세요/);
  assert.doesNotMatch(text(), /가짜회사|가짜로/);

  assert.deepEqual(JSON.parse(window.sessionStorage.getItem("checkout")!), {
    buyerId: 2,
    items: [{ optionId: 1, quantity: 1, price: 39_000 }],
    addressId: 6,
    addressVersion: 1,
  });
  const stored = JSON.stringify({ ...window.sessionStorage });
  assert.doesNotMatch(stored, /가짜|01000000000|00000000000/);
});

test("T-459-26 답을 모르는 주문이 남았으면 주문서에 다시 와도 새 번호로 사지 않는다", async (t) => {
  // 앞서 보내고 답을 못 받은 주문이 탭에 남아 있다.
  sentOrders.keepSent({
    requestId: "earlier",
    buyerId: jimin.id,
    delivery: { addressId: 5, version: 1 },
    items: [{ optionId: 1, broadcastId: null, quantity: 1, unitPrice: 39_000 }],
  });
  await checkout(t);
  assert.ok(buttons(/앞의 주문을 먼저 확인해 주세요/)[0].disabled);
  assert.equal(orders().length, 0);

  await press(/다시 시도하기/);
  assert.equal(orders()[0].key, "earlier");
});

test("T-459-27 주문서에 바로 들어오면 장바구니로 안내한다", async (t) => {
  server.member = jimin;
  server.addresses = [HOME];
  server.cart = [KNIT];
  await show(t, "/checkout");
  assert.match(text(), /주문할 상품을 장바구니에서 골라 주세요/);
  assert.equal(main.querySelector("a")!.getAttribute("href"), "/cart");
});

test("T-459-28 주문서를 연 사이에 가격이 바뀌면 주문하지 않고, 새 가격을 본 뒤에 다시 눌러야 한다", async (t) => {
  await checkout(t);
  server.cart = [{ ...KNIT, price: 45_000 }];
  server.orderAnswers = [{ code: "PRICE_CHANGED" }];
  await press(PAY);
  assert.equal(orders()[0].body.items[0].unitPrice, 39_000);
  assert.match(text(), /가격이 바뀌었으니/);
  assert.equal(orders().length, 1);

  await press(/1가지 45,000원 결제하기/);
  assert.equal(orders()[1].body.items[0].unitPrice, 45_000);
});

test("T-459-29 주문서를 연 사이에 품절되면 결제할 수 없다", async (t) => {
  await checkout(t);
  server.cart = [{ ...KNIT, stock: 0 }];
  await comeBack();
  assert.match(text(), /품절됐거나 남은 수량이 부족한/);
  assert.ok(buttons(/장바구니에서 수량을 확인해 주세요/)[0].disabled);
});

const recipient = () =>
  main.querySelector<HTMLInputElement>("input[name=recipient]");
const filledByOther = async () => {
  server.addresses = [WORK];
  await comeBack();
};

test("T-459-30 첫 배송지를 적는 중에 다른 탭이 더해도 적던 글이 남고, 그만두기 전에는 결제할 수 없다", async (t) => {
  server.member = jimin;
  server.addresses = [];
  server.cart = [KNIT];
  server.orderAnswers = [];
  checkouts.keepCheckout({
    buyerId: jimin.id,
    items: [{ optionId: 1, quantity: 1, price: 39_000 }],
  });
  await show(t, "/checkout");
  await write("recipient", "적던 이름");

  await filledByOther();
  assert.equal(recipient()?.value, "적던 이름");
  assert.ok(buttons(/받는 곳을 저장해 주세요/)[0].disabled);
  assert.equal(buttons(PAY).length, 0);

  await press(/^그만두기$/);
  assert.equal(recipient(), null);
  assert.match(text(), /가짜회사/);
  await press(PAY);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 6, version: 1 });
});

test("T-459-31 첫 배송지를 저장하면 칸이 닫히고, 다른 탭이 더했어도 방금 저장한 것으로 결제한다", async (t) => {
  server.member = jimin;
  server.addresses = [];
  server.cart = [KNIT];
  server.orderAnswers = [];
  checkouts.keepCheckout({
    buyerId: jimin.id,
    items: [{ optionId: 1, quantity: 1, price: 39_000 }],
  });
  await show(t, "/checkout");
  await write("recipient", "새로 적은 이");
  await write("phone", "01000000000");
  await write("zonecode", "00000");
  await write("address", "시험시 가짜로 3");
  await filledByOther();

  await press(/배송지 저장하기/);
  assert.equal(recipient(), null);
  assert.match(text(), /새로 적은 이/);
  await press(PAY);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 8, version: 1 });
});

test("T-459-32 구매 창에서도 첫 배송지를 적던 글이 남고, 그만두기 전에는 결제할 수 없다", async (t) => {
  server.member = jimin;
  server.addresses = [];
  server.cart = [];
  server.orderAnswers = [];
  await show(t, "/broadcasts/3");
  await press(/^구매$/);
  await write("recipient", "적던 이름");

  await filledByOther();
  assert.equal(recipient()?.value, "적던 이름");
  assert.ok(buttons(/39,000원 결제하기/)[0].disabled);

  await press(/^그만두기$/);
  assert.equal(recipient(), null);
  await press(/39,000원 결제하기/);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 6, version: 1 });
});

test("T-459-33 답을 못 받은 주문이 장바구니에서 빠졌으면 보낸 가짓수와 금액을 보인다", async (t) => {
  await checkout(t);
  server.orderAnswers = ["lost"];
  await press(PAY);
  server.cart = [];
  await comeBack();
  assert.match(text(), /장바구니에 없는 상품 1가지 · 39,000원/);
  assert.match(text(), /낼 돈39,000원/);
  assert.ok(buttons(/앞의 주문을 먼저 확인해 주세요/)[0].disabled);
});

test("T-459-34 답을 모르는 동안 다른 탭에서 수량을 바꿔도 보낸 수량과 금액을 보인다", async (t) => {
  await checkout(t);
  server.orderAnswers = ["lost"];
  await press(PAY);
  server.cart = [{ ...KNIT, quantity: 3, price: 45_000 }];
  await comeBack();
  assert.match(text(), /1개 · 39,000원/);
  assert.match(text(), /낼 돈39,000원/);
  assert.doesNotMatch(text(), /135,000|3개/);
});

test("T-459-35 다른 탭이 같은 장바구니를 먼저 결제했으면 한 번만 보내고 내 주문을 안내한다", async (t) => {
  await checkout(t);
  server.cart = [];
  server.orderAnswers = [{ code: "CART_CHANGED" }];
  await press(PAY);
  assert.equal(orders().length, 1);
  assert.match(text(), /다른 창에서 장바구니가 바뀌었어요/);
  assert.ok(main.querySelector('a[href="/orders"]'));
  assert.equal(buttons(/결제하기/).length, 0);
});

test("T-459-36 탭을 복제하면 답을 모르는 주문은 같은 번호로 묻고, 한쪽의 배송지 선택은 다른 쪽을 바꾸지 않는다", async (t) => {
  const copy = () => ({
    checkout: JSON.parse(window.sessionStorage.getItem("checkout")!),
    orders: JSON.parse(window.sessionStorage.getItem("cartOrders") ?? "[]"),
  });
  /** 복제한 탭의 저장소. 원본과 같은 것을 따로 갖는다. */
  let copied!: ReturnType<typeof copy>;

  await t.test("원본에서 답을 못 받는다", async (t) => {
    await checkout(t);
    server.orderAnswers = ["lost"];
    await press(PAY);
    copied = copy();
  });
  const first = orders()[0];
  await t.test("복제한 탭은 새 번호로 사지 않는다", async (t) => {
    checkouts.keepCheckout(copied.checkout);
    sentOrders.keepSent(copied.orders[0]);
    await show(t, "/checkout");
    assert.equal(orders().length, 0);
    await press(/다시 시도하기/);
    assert.equal(orders()[0].key, first.key);
    assert.deepEqual(orders()[0].body, first.body);
  });
  await t.test("복제한 뒤 원본에서 다른 곳을 고른다", async (t) => {
    await checkout(t);
    copied = copy();
    await press(/다른 곳 고르기/);
    await act(async () =>
      main
        .querySelectorAll<HTMLInputElement>("input[name=delivery]")[1]
        .click(),
    );
    assert.equal(copy().checkout.addressId, 6);
    assert.equal(copied.checkout.addressId, 5);
  });
  await t.test("복제한 탭은 복제할 때의 곳으로 산다", async (t) => {
    checkouts.keepCheckout(copied.checkout);
    await show(t, "/checkout");
    await press(PAY);
    assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 1 });
  });
});

test("T-459-37 구매 창에서 다른 탭이 로그아웃하면 로그인이 풀렸다고 하고 주소를 숨긴다", async (t) => {
  server.member = jimin;
  server.addresses = [HOME];
  server.cart = [];
  server.orderAnswers = [];
  await show(t, "/broadcasts/3");
  await press(/^구매$/);
  assert.match(text(), /가짜집/);

  server.member = null;
  await act(async () => sessionSync.notifySessionChanged());
  await settle();
  assert.match(text(), /로그인이 풀렸어요/);
  assert.doesNotMatch(text(), /로그인한 계정이 바뀌었어요|가짜집|시험시/);
});

const alerts = () =>
  [...main.querySelectorAll("[role=alert]")]
    .map(({ textContent }) => textContent)
    .join(" ");

test("T-459-38 주문서에서 다른 탭이 고친 주소는 확인하기 전에는 보내지 않는다", async (t) => {
  await checkout(t);
  server.addresses = [editedHome, WORK];
  await comeBack();
  await settle(600);
  assert.match(alerts(), /받는 곳이 바뀌었어요/);
  assert.match(text(), /시험시 새길 9/);
  const blocked = buttons(/바뀐 받는 곳을 확인해 주세요/)[0];
  assert.ok(blocked.disabled);
  await act(async () => blocked.click());
  assert.equal(orders().length, 0);

  await press(/이 주소 확인/);
  assert.equal(alerts(), "");
  await press(PAY);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 2 });
});

test("T-459-39 구매 창에서도 다른 탭이 고친 주소는 확인하기 전에는 보내지 않는다", async (t) => {
  server.member = jimin;
  server.addresses = [HOME, WORK];
  server.cart = [];
  server.orderAnswers = [];
  await show(t, "/broadcasts/3");
  await press(/^구매$/);
  server.addresses = [editedHome, WORK];
  await comeBack();
  await settle(600);
  assert.match(alerts(), /받는 곳이 바뀌었어요/);
  assert.match(
    main.querySelector("#order-guide")!.textContent!,
    /받는 곳이 바뀌었어요. 확인해야 주문할 수 있어요/,
  );
  const pay = buttons(/39,000원 결제하기/)[0];
  assert.ok(pay.disabled);
  await act(async () => pay.click());
  assert.equal(orders().length, 0);

  await press(/이 주소 확인/);
  await press(/39,000원 결제하기/);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 2 });
});

test("T-459-40 주문서를 새로 고친 사이에 고친 주소도 확인받고, 버전 없이 남은 것도 확인받는다", async (t) => {
  const seen = {
    buyerId: 2,
    items: [{ optionId: 1, quantity: 1, price: 39_000 }],
  };
  await t.test("처음 본다", async (t) => {
    await checkout(t);
    assert.deepEqual(JSON.parse(window.sessionStorage.getItem("checkout")!), {
      ...seen,
      addressId: 5,
      addressVersion: 1,
    });
    assert.doesNotMatch(
      JSON.stringify({ ...window.sessionStorage }),
      /가짜|01000000000/,
    );
  });
  for (const [name, addressVersion] of [
    ["새로 고친다", 1],
    ["버전 없이 남았다", undefined],
  ] as const) {
    await t.test(name, async (t) => {
      server.addresses = [editedHome, WORK];
      checkouts.keepCheckout({ ...seen, addressId: 5, addressVersion });
      await show(t, "/checkout");
      assert.match(alerts(), /받는 곳이 바뀌었어요/);
      assert.ok(buttons(/바뀐 받는 곳을 확인해 주세요/)[0].disabled);
      await press(/이 주소 확인/);
      await press(PAY);
      assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 2 });
    });
  }
});

test("T-459-41 이 탭에서 고쳐 저장하면 다시 묻지 않고 새 버전으로 보낸다", async (t) => {
  await checkout(t);
  await press(/^고치기$/);
  await write("detail", "내가 적은 203호");
  const seen: string[] = [];
  const watcher = new window.MutationObserver(() => seen.push(alerts()));
  watcher.observe(main, { subtree: true, childList: true });
  await press(/배송지 저장하기/);
  watcher.disconnect();
  assert.doesNotMatch(seen.join(" "), /바뀌었어요/);
  await press(PAY);
  assert.deepEqual(orders()[0].body.delivery, { addressId: 5, version: 2 });
});

test("T-459-42 삭제를 묻는 사이에 다른 탭이 고치면 지우지 않고 까닭을 알린다", async (t) => {
  server.member = jimin;
  server.addresses = [HOME];
  server.cart = [];
  await show(t, "/me");
  await press(/^지우기$/);
  server.addresses = [editedHome];
  await comeBack();
  // 연 창의 지우기를 누른다.
  await act(async () =>
    [...main.querySelectorAll<HTMLButtonElement>("dialog[open] button")]
      .find(({ textContent }) => textContent === "지우기")!
      .click(),
  );
  await settle();
  assert.equal(
    sent.find(({ method }) => method === "DELETE")!.path,
    "/api/addresses/5?version=1",
  );
  assert.equal(server.addresses.length, 1);
  assert.match(text(), /시험시 새길 9/);
  assert.match(alerts(), /막힘/);
});

/** 니트를 방송에서 담은 것. */
const fromLive = (hostNickname: string | null, id = 3): CartItem => ({
  ...KNIT,
  companyNickname: "살구상점",
  broadcast: { id, title: "겨울 방송", onAir: true, hostNickname },
});
/** 주문서의 상품 줄마다 적힌 글. */
const lines = () =>
  [...main.querySelectorAll('section[aria-label="주문할 상품"] li')].map((li) =>
    [...li.querySelectorAll("p")].map(({ textContent }) => textContent),
  );
const PRICE = "1개 · 39,000원";

async function checkoutWith(t: TestContext, ...cart: CartItem[]) {
  server.member = jimin;
  server.addresses = [HOME];
  server.cart = cart;
  server.orderAnswers = [];
  checkouts.keepCheckout({
    buyerId: jimin.id,
    items: cart.map(({ optionId, quantity, price }) => ({
      optionId,
      quantity,
      price,
    })),
  });
  await show(t, "/checkout");
}

test("T-370-3 상품 줄마다 파는 기업을 보이고, 방송에서 담은 것은 진행자를 나눠 보인다", async (t) => {
  await checkoutWith(
    t,
    { ...KNIT, companyNickname: "살구상점" },
    {
      ...fromLive("민지"),
      optionId: 2,
      companyNickname: "감귤상회",
      name: "감귤상회 숏 패딩",
      optionName: "아이보리",
    },
    // 기업이 직접 진행한 방송.
    { ...fromLive(null, 4), optionId: 3 },
  );
  assert.deepEqual(lines(), [
    ["판매자 살구상점", "소프트 니트", PRICE],
    ["판매자 감귤상회", "진행 민지", "숏 패딩, 아이보리", PRICE],
    ["판매자 살구상점", "소프트 니트", PRICE],
  ]);
  // '판매자'는 스크린 리더에만 읽힌다.
  assert.equal(main.querySelector("li .sr-only")!.textContent, "판매자 ");
});

test("T-370-4 판매자와 진행자 칸이 없는 옛 응답도 주문서를 보인다", async (t) => {
  await checkoutWith(t, KNIT, {
    ...KNIT,
    optionId: 2,
    broadcast: { id: 3, title: "겨울 방송", onAir: true },
  });
  assert.deepEqual(lines(), [
    ["소프트 니트", PRICE],
    ["소프트 니트", PRICE],
  ]);
  assert.equal(buttons(/2가지 78,000원 결제하기/).length, 1);
});

test("T-370-5 다른 탭에서 방송을 바꿔 담거나 방송이 끝나면 다시 읽은 것을 보인다", async (t) => {
  await checkoutWith(t, fromLive("민지"));
  server.cart = [fromLive("서연", 4)];
  await comeBack();
  assert.deepEqual(lines(), [
    ["판매자 살구상점", "진행 서연", "소프트 니트", PRICE],
  ]);

  server.cart = [{ ...fromLive("서연", 4), broadcast: null }];
  await comeBack();
  assert.deepEqual(lines(), [["판매자 살구상점", "소프트 니트", PRICE]]);
});

test("T-370-6 답을 모르는 동안에도 보이고, 다른 방송으로 바꿔 담으면 그 진행자는 보이지 않는다", async (t) => {
  await checkoutWith(t, fromLive("민지"));
  server.orderAnswers = ["lost"];
  await press(PAY);
  const sentLine = ["판매자 살구상점", "진행 민지", "소프트 니트", PRICE];
  assert.deepEqual(lines(), [sentLine]);

  await comeBack();
  assert.deepEqual(lines(), [sentLine]);

  server.cart = [fromLive("서연", 4)];
  await comeBack();
  assert.deepEqual(lines(), [["판매자 살구상점", "소프트 니트", PRICE]]);
});
