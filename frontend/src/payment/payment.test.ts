import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createRoot } from "react-dom/client";
import { createMemoryRouter, RouterProvider } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Member } from "../api/auth";
import type { BroadcastProduct } from "../api/broadcasts";
import type { CartItem } from "../api/cart";
import type * as OrdersApi from "../api/orders";
import type * as Checkouts from "../cart/checkout";
import type * as PaymentsApi from "../api/payments";
import type * as SentOrders from "../cart/sentOrder";
import type * as Attempts from "../order/attempts";
import type { useOrder as UseOrder } from "../order/useOrder";

const { window } = new JSDOM("<main></main>", {
  url: "http://localhost/cart",
});
const main = window.document.querySelector("main")!;
const jimin: Member = {
  id: 2,
  email: "buyer@example.com",
  nickname: "지민",
  role: "BUYER",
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
const ID = "00000000-0000-4000-8000-000000000001";
const PAID = {
  orderId: 7,
  totalAmount: 39_000,
  orderedAt: "2026-12-30T00:00:00Z",
  payment: null,
};
const PENDING = {
  ...PAID,
  payment: {
    id: ID,
    clientKey: "test_ck_1",
    orderName: "소프트 니트",
    payUntil: "2026-12-30T00:10:00Z",
  },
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

type Answer = { data?: unknown; code?: string };
type Sent = {
  path: string;
  body: unknown;
  requestId: string | null;
  signal: AbortSignal | null | undefined;
};
/** 토스 창에서 일어날 일. */
type Window = (request: Record<string, unknown>) => Promise<unknown>;

let vite: ViteDevServer;
let show: (
  t: TestContext,
  path: string,
  answers: Record<string, () => Answer>,
  toss?: Window,
) => Promise<void>;
let sent: Sent[] = [];
let openWindow: Window | undefined;
let payments: typeof PaymentsApi;
let orders: typeof OrdersApi;
let checkouts: typeof Checkouts;
let sentOrders: typeof SentOrders;
let attempts: typeof Attempts;

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    location: window.location,
    addEventListener: window.addEventListener.bind(window),
    removeEventListener: window.removeEventListener.bind(window),
    sessionStorage: window.sessionStorage,
    HTMLElement: window.HTMLElement,
    HTMLInputElement: window.HTMLInputElement,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  // 진짜 SDK는 이것이 있으면 토스의 스크립트를 받지 않는다. 한 번 읽은 것을 계속 쓰므로 하나만 둔다.
  const requestPayment: Window = (request) => openWindow!(request);
  Object.assign(window, {
    TossPayments: () => ({ payment: () => ({ requestPayment }) }),
  });
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const { queryClient } = await vite.ssrLoadModule("/src/api/queries.ts");
  const { MemberProvider } = await vite.ssrLoadModule("/src/auth/member.tsx");
  const { CartPage } = await vite.ssrLoadModule("/src/pages/CartPage.tsx");
  const { CheckoutPage } = await vite.ssrLoadModule(
    "/src/pages/CheckoutPage.tsx",
  );
  const { PaymentPage } = await vite.ssrLoadModule(
    "/src/pages/PaymentPage.tsx",
  );
  const load = async <T>(path: string) => (await vite.ssrLoadModule(path)) as T;
  payments = await load("/src/api/payments.ts");
  checkouts = await load("/src/cart/checkout.ts");
  orders = await load("/src/api/orders.ts");
  sentOrders = await load("/src/cart/sentOrder.ts");
  attempts = await load("/src/order/attempts.ts");
  const { useOrder } = await load<{ useOrder: typeof UseOrder }>(
    "/src/order/useOrder.ts",
  );
  /** 방송 화면에서 사는 일만 남긴 것. */
  const Shop = () => {
    const order = useOrder(3, [PADDING], false);
    return h(
      "div",
      null,
      h("button", { onClick: () => order.open(PADDING) }, "구매"),
      h(
        "button",
        { onClick: () => order.confirm({ addressId: 5, version: 1 }) },
        "결제하기",
      ),
      `단계 ${order.sheet?.step}`,
    );
  };
  show = async (t, path, answers, toss) => {
    window.document.cookie = "XSRF-TOKEN=jimin1";
    // 앞의 시험이 고른 것이 남지 않게 한다.
    checkouts.dropCheckout();
    sent = [];
    openWindow = toss;
    t.mock.method(console, "warn", () => {});
    t.mock.method(
      globalThis,
      "fetch",
      async (url: string, init: RequestInit = {}) => {
        if (init.method === "POST") {
          sent.push({
            path: url,
            body: init.body && JSON.parse(String(init.body)),
            requestId: new Headers(init.headers).get("Idempotency-Key"),
            signal: init.signal,
          });
        }
        const answer: () => Answer =
          url === ME
            ? (answers[ME] ?? (() => ({ data: jimin })))
            : url === ADDRESSES
              ? () => ({ data: [HOME] })
              : answers[url];
        const { data, code } = answer();
        return code
          ? Response.json(
              { success: false, data: null, error: { code, message: "막힘" } },
              { status: 409 },
            )
          : Response.json({ success: true, data, error: null });
      },
    );
    const router = createMemoryRouter(
      [
        { path: "/cart", element: h(CartPage) },
        { path: "/checkout", element: h(CheckoutPage) },
        { path: "/payment", element: h(PaymentPage) },
        { path: "/broadcasts/3", element: h(Shop) },
      ],
      { initialEntries: [path] },
    );
    const root = createRoot(main);
    t.after(async () => {
      await act(() => root.unmount());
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

const settle = (ms = 100) =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, ms)));
const press = async (label: RegExp) => {
  // 화면이 바뀐 뒤 0.5초 안에 누른 것은 useDoublePress가 막는다.
  await settle(600);
  const button = [...main.querySelectorAll("button")].find(
    ({ textContent, disabled }) => label.test(textContent!) && !disabled,
  );
  assert.ok(button, `${label} 버튼이 없음: ${main.textContent}`);
  await act(async () => button.click());
  await settle();
};
const paths = () => sent.map(({ path }) => path);

const ME = "/api/auth/me";
const ORDER = "/api/orders";
const ADDRESSES = "/api/addresses";
const HOME = {
  id: 5,
  recipient: "시험",
  phone: "01000000000",
  zonecode: "00000",
  address: "시험시 가짜로 1",
  detail: "",
  isDefault: true,
  version: 1,
};
const CONFIRM = `/api/payments/${ID}/confirm`;
const ABANDON = `/api/payments/${ID}/abandon`;
const cartOf = (...items: CartItem[]) => ({
  "/api/cart": () => ({ data: { items } }),
});

const page = () => window.document.body.textContent!;
const saved = () => window.sessionStorage.getItem("openedPayment");
/** 토스로 떠나기 직전에 남은 것. */
const leave = (from = "/broadcasts/3") =>
  window.sessionStorage.setItem(
    "openedPayment",
    JSON.stringify({ id: ID, requestId: "r", from }),
  );
/** 이만큼 기다리는 것을 줄인다. */
function hurry(t: TestContext, long: number, short: number) {
  const real = globalThis.setTimeout;
  t.mock.method(globalThis, "setTimeout", ((
    work: () => void,
    ms?: number,
    ...rest: []
  ) => real(work, ms === long ? short : ms, ...rest)) as typeof setTimeout);
}
const failWith = (code: string) =>
  Promise.reject(Object.assign(new Error("x"), { code }));

test("T-336-14 토스 창에서 확인하면 승인까지 마친 뒤에 결제했다고 알린다", async (t) => {
  let asked = {};
  let approve!: (result: unknown) => void;
  await show(
    t,
    "/cart",
    {
      ...cartOf(KNIT),
      [ORDER]: () => ({ data: PENDING }),
      [CONFIRM]: () => ({ data: PAID }),
    },
    (request) => {
      asked = request;
      return new Promise((resolve) => (approve = resolve));
    },
  );
  await press(/주문하기/);
  await press(/결제하기/);
  assert.deepEqual(asked, {
    method: "CARD",
    amount: { currency: "KRW", value: 39_000 },
    orderId: ID,
    orderName: "소프트 니트",
  });
  assert.doesNotMatch(main.textContent!, /결제했어요/);
  assert.deepEqual(paths(), [ORDER]);

  await act(async () =>
    approve({ paymentKey: "k", amount: { value: 39_000 } }),
  );
  await settle();
  assert.match(main.textContent!, /39,000원 결제했어요/);
  assert.deepEqual(paths(), [ORDER, CONFIRM]);
  assert.deepEqual(sent[1].body, { paymentKey: "k", amount: 39_000 });
  assert.equal(window.sessionStorage.getItem("openedPayment"), null);
  assert.equal(window.sessionStorage.getItem("cartOrders"), "[]");
});

test("T-336-21 토스 창이 떠 있는 동안에만 언제까지 결제해야 하는지 알린다", async (t) => {
  const DEADLINE = /오전 9:10까지 결제하지 않으면 주문이 취소돼요/;
  let close!: () => void;
  await show(
    t,
    "/cart",
    {
      ...cartOf(KNIT),
      [ORDER]: () => ({ data: PENDING }),
      [ABANDON]: () => ({ data: null }),
    },
    () =>
      new Promise((_, reject) => {
        close = () =>
          reject(Object.assign(new Error("x"), { code: "USER_CANCEL" }));
      }),
  );
  assert.doesNotMatch(page(), /주문이 취소돼요/);
  await press(/주문하기/);
  await press(/결제하기/);
  assert.match(page(), DEADLINE);

  await act(async () => close());
  await settle();
  assert.doesNotMatch(page(), /주문이 취소돼요/);
});

test("T-336-22 창 없이 토스로 넘어가는 휴대폰에서만, 누르기 전에 10분 안에 결제하라고 알린다", async (t) => {
  const GUIDE = /10분 안에 결제하지 않으면 취소돼요/;
  const devices = {
    Android: "Mozilla/5.0 (Linux; Android 10; K) Mobile Safari/537.36",
    iPhone: "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)",
    PC: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/140.0.0.0",
  };
  for (const [device, userAgent] of Object.entries(devices)) {
    await t.test(device, async (t) => {
      t.mock.getter(navigator, "userAgent", () => userAgent);
      await show(t, "/cart", cartOf(KNIT));
      await press(/주문하기/);
      assert.match(main.textContent!, /누르면 결제 창이 열려요/);
      assert.equal(GUIDE.test(main.textContent!), device !== "PC");
    });
  }
});

test("T-336-15 창을 닫으면 재고를 풀고 까닭을 알리고, 다시 누르면 새 번호로 주문한다", async (t) => {
  await show(
    t,
    "/cart",
    {
      ...cartOf(KNIT),
      [ORDER]: () => ({ data: PENDING }),
      [ABANDON]: () => ({ data: null }),
    },
    () =>
      Promise.reject(Object.assign(new Error("x"), { code: "USER_CANCEL" })),
  );
  await press(/주문하기/);
  await press(/결제하기/);
  assert.match(main.textContent!, /주문하지 않았어요. 결제를 그만뒀어요/);
  assert.deepEqual(paths(), [ORDER, ABANDON]);

  await press(/결제하기/);
  assert.deepEqual(paths(), [ORDER, ABANDON, ORDER, ABANDON]);
  assert.notEqual(sent[0].requestId, sent[2].requestId);
});

test("T-336-8 창을 닫았는데 다른 창에서 이미 결제했거나 승인을 기다리면, 새로 주문하지 않고 그 결과를 묻는다", async (t) => {
  /** 다른 창이 승인을 부탁했고, 이만큼 물은 뒤에 결과가 나온다. */
  const goingOn = (asks: number, end: Answer, then?: () => Answer) => {
    let placed = 0;
    let asked = 0;
    return {
      ...cartOf(KNIT),
      [ORDER]: () => ({ data: ++placed === 1 ? PENDING : PAID }),
      [ABANDON]: () => {
        if (++asked > asks) return end;
        // 처음에는 기다린다는 답을 듣고, 그다음부터 다른 일이 생긴다.
        return asked > 1 && then ? then() : { code: "PAYMENT_CONFIRMING" };
      },
    };
  };
  const paid = { code: "INVALID_STATE" };
  const close: Window = () => failWith("USER_CANCEL");
  /** 모두 같은 주문을 물었는가. */
  const isSameOrder = () =>
    new Set(sent.filter(({ path }) => path === ORDER).map((s) => s.requestId))
      .size === 1;
  /** 답이 화면에 오지 않는다. 하나는 통신이 끊기고, 하나는 중간의 서버가 엉뚱한 답을 준다. */
  const lost = {
    "통신이 끊겼다": () => {
      throw new TypeError("fetch failed");
    },
    "엉뚱한 답이 왔다": () => ({ code: "BAD_RESPONSE" }),
  };
  const screens = {
    "/cart": { open: [/주문하기/, /결제하기/], done: /39,000원 결제했어요/ },
    "/broadcasts/3": { open: [/구매/, /결제하기/], done: /단계 done/ },
  };
  for (const [path, { open, done }] of Object.entries(screens)) {
    await t.test(`${path} 이미 결제했다`, async (t) => {
      await show(t, path, goingOn(0, paid), close);
      for (const label of open) await press(label);
      assert.match(main.textContent!, done);
      assert.deepEqual(paths(), [ORDER, ABANDON, ORDER]);
      assert.ok(isSameOrder());
    });
    await t.test(`${path} 기다리니 결제됐다`, async (t) => {
      hurry(t, 2_000, 20);
      const answers = goingOn(2, paid);
      const seen: string[] = [];
      const abandon = answers[ABANDON];
      answers[ABANDON] = () => {
        seen.push(page());
        return abandon();
      };
      await show(t, path, answers, close);
      for (const label of open) await press(label);
      assert.match(main.textContent!, done);
      assert.deepEqual(paths(), [ORDER, ABANDON, ABANDON, ABANDON, ORDER]);
      assert.ok(isSameOrder());
      // 토스 창은 이미 닫혔다.
      assert.doesNotMatch(seen.at(-1)!, /주문이 취소돼요|단계 undefined/);
    });
    await t.test(`${path} 기다리니 거절됐다`, async (t) => {
      hurry(t, 2_000, 20);
      await show(t, path, goingOn(1, { data: null }), close);
      for (const label of open) await press(label);
      assert.match(main.textContent!, /주문하지 않았어요|단계 unpaid/);
      assert.deepEqual(paths(), [ORDER, ABANDON, ABANDON]);
    });
    for (const [what, then] of Object.entries(lost)) {
      await t.test(`${path} 기다리는 사이에 ${what}`, async (t) => {
        hurry(t, 2_000, 20);
        await show(t, path, goingOn(2, paid, then), close);
        for (const label of open) await press(label);
        assert.match(main.textContent!, done);
        assert.deepEqual(paths(), [ORDER, ABANDON, ABANDON, ABANDON, ORDER]);
        assert.ok(isSameOrder());
      });
    }
    await t.test(`${path} 처음부터 끝까지 답을 못 듣는다`, async (t) => {
      hurry(t, 2_000, 0);
      const answers = {
        ...goingOn(Infinity, paid),
        [ABANDON]: lost["통신이 끊겼다"],
      };
      await show(t, path, answers, close);
      for (const label of open) await press(label);
      await settle(300);
      assert.doesNotMatch(main.textContent!, /주문하지 않았어요|단계 unpaid/);
      assert.match(main.textContent!, /확인하지 못했어요|단계 unknown/);
      assert.equal(paths().length, 13);

      await press(/다시 시도하기|결제하기/);
      assert.match(main.textContent!, done);
      assert.ok(isSameOrder());
    });
    await t.test(`${path} 그만두다 로그인이 풀린다`, async (t) => {
      const answers = {
        ...goingOn(Infinity, paid),
        [ABANDON]: () => ({ code: "UNAUTHORIZED" }),
      };
      await show(t, path, answers, close);
      for (const label of open) await press(label);
      assert.doesNotMatch(main.textContent!, /않았어요|단계 (unpaid|ask)/);
      assert.match(main.textContent!, /확인하지 못했어요|단계 unknown/);

      await press(/다시 시도하기|결제하기/);
      assert.match(main.textContent!, done);
      assert.ok(isSameOrder());
    });
    await t.test(`${path} 결제된 주문을 묻다 로그인이 풀린다`, async (t) => {
      const orders: Answer[] = [{ data: PENDING }, { code: "UNAUTHORIZED" }];
      const answers = {
        ...goingOn(0, paid),
        [ORDER]: () => orders.shift() ?? { data: PAID },
      };
      await show(t, path, answers, close);
      for (const label of open) await press(label);
      assert.doesNotMatch(main.textContent!, /않았어요|단계 (login|ask)/);
      assert.match(main.textContent!, /확인하지 못했어요|단계 unknown/);

      await press(/다시 시도하기|결제하기/);
      assert.match(main.textContent!, done);
      assert.ok(isSameOrder());
    });
    await t.test(
      `${path} 서버에 키가 없어 승인을 부탁하지 못한다`,
      async (t) => {
        const answers = {
          ...goingOn(0, paid),
          [CONFIRM]: () => ({ code: "PAYMENT_UNAVAILABLE" }),
        };
        const approved = { paymentKey: "k", amount: { value: 39_000 } };
        await show(t, path, answers, () => Promise.resolve(approved));
        for (const label of open) await press(label);
        assert.match(
          main.textContent!,
          /지금은 결제할 수 없어요|단계 cannotPay/,
        );
        assert.deepEqual(paths(), [ORDER, CONFIRM]);
      },
    );
    await t.test(`${path} 다른 창에서 결제하고 취소까지 했다`, async (t) => {
      const orders: Answer[] = [{ data: PENDING }, { code: "ORDER_CANCELED" }];
      const answers = {
        ...goingOn(0, paid),
        [ORDER]: () => orders.shift()!,
      };
      await show(t, path, answers, close);
      for (const label of open) await press(label);
      assert.match(main.textContent!, /이미 취소한 주문|단계 canceled/);
    });
    await t.test(`${path} 끝내 모른다`, async (t) => {
      hurry(t, 2_000, 0);
      await show(t, path, goingOn(Infinity, paid), close);
      for (const label of open) await press(label);
      await settle(300);
      assert.match(main.textContent!, /확인하지 못했어요|단계 unknown/);
      assert.equal(paths().length, 13);

      await press(/다시 시도하기|결제하기/);
      assert.match(main.textContent!, done);
      assert.ok(isSameOrder());
    });
  }

  const back = "/payment?code=PAY_PROCESS_CANCELED";
  await t.test("휴대폰에서 돌아오니 이미 결제했다", async (t) => {
    leave();
    await show(t, back, goingOn(0, paid));
    assert.match(main.textContent!, /다른 창에서 이미 결제한 주문이에요/);
    assert.doesNotMatch(main.textContent!, /결제하지 않았어요/);
    assert.ok(main.querySelector('a[href="/orders"]'));
    assert.equal(saved(), null);
  });
  for (const [what, then] of Object.entries(lost)) {
    await t.test(`휴대폰에서 돌아와 기다리는 사이에 ${what}`, async (t) => {
      hurry(t, 2_000, 20);
      leave();
      await show(t, back, goingOn(2, paid, then));
      await settle();
      assert.match(main.textContent!, /다른 창에서 이미 결제한 주문이에요/);
      assert.deepEqual(paths(), [ABANDON, ABANDON, ABANDON]);
      assert.equal(saved(), null);
    });
  }
  await t.test("휴대폰에서 돌아왔는데 아직 모른다", async (t) => {
    hurry(t, 2_000, 0);
    leave();
    await show(t, back, goingOn(12, paid));
    await settle(300);
    assert.match(main.textContent!, /결제됐는지 확인하지 못했어요/);
    assert.ok(saved());

    await press(/다시/);
    assert.match(main.textContent!, /다른 창에서 이미 결제한 주문이에요/);
    assert.equal(saved(), null);
  });
});

test("T-336-16 휴대폰에서는 토스로 넘어가고, 결제하지 않고 뒤로 오면 창을 닫은 것과 같다", async (t) => {
  const asked: Record<string, unknown>[] = [];
  const answers = {
    ...cartOf(KNIT),
    [ORDER]: () => ({ data: PENDING }),
    [ABANDON]: () => ({ data: null }),
  };
  await t.test("넘어간다", async (left) => {
    await show(left, "/cart", answers, (request) => {
      asked.push(request);
      return request.successUrl
        ? new Promise(() => {})
        : Promise.reject(
            Object.assign(new Error("x"), { code: "INVALID_PARAMETERS" }),
          );
    });
    await press(/주문하기/);
    await press(/결제하기/);
    assert.equal(asked.length, 2);
    assert.equal(asked[1].successUrl, "http://localhost/payment");
    assert.equal(asked[1].failUrl, "http://localhost/payment");
    assert.deepEqual(paths(), [ORDER]);
  });
  await t.test("뒤로 온다", async (back) => {
    await show(back, "/cart", answers);
    await settle();
    assert.deepEqual(paths(), [ABANDON]);
    assert.match(main.textContent!, /주문하지 않았어요. 결제를 그만뒀어요/);
  });
});

test("T-336-17 휴대폰에서 돌아오면 승인을 마치고, 답을 못 들으면 들을 때까지 같은 것을 다시 묻는다", async (t) => {
  window.sessionStorage.setItem(
    "openedPayment",
    JSON.stringify({ id: ID, requestId: "r", from: "/broadcasts/3" }),
  );
  window.sessionStorage.setItem(
    "cartOrders",
    JSON.stringify([{ requestId: "r", buyerId: 2, items: [] }]),
  );
  let asked = 0;
  await show(t, `/payment?paymentKey=k&orderId=${ID}&amount=39000`, {
    [CONFIRM]: () =>
      ++asked === 1 ? { code: "PAYMENT_CONFIRMING" } : { data: PAID },
  });
  assert.match(main.textContent!, /결제를 확인하는 중/);
  await settle(2_100);
  assert.match(main.textContent!, /39,000원 결제했어요/);
  assert.deepEqual(paths(), [CONFIRM, CONFIRM]);
  assert.deepEqual(sent[1].body, { paymentKey: "k", amount: 39_000 });
  assert.ok(main.querySelector('a[href="/broadcasts/3"]'));
  assert.equal(window.sessionStorage.getItem("openedPayment"), null);
});

test("T-336-18 휴대폰에서 결제하지 않고 돌아오면 재고를 풀고, 주소에 적힌 글은 보이지 않는다", async (t) => {
  window.sessionStorage.setItem(
    "openedPayment",
    JSON.stringify({ id: ID, requestId: "r", from: "/cart" }),
  );
  await show(t, "/payment?code=PAY_PROCESS_CANCELED&message=여기로송금하세요", {
    [ABANDON]: () => ({ data: null }),
  });
  assert.match(main.textContent!, /결제하지 않았어요. 결제를 그만뒀어요/);
  assert.doesNotMatch(main.textContent!, /송금/);
  assert.deepEqual(paths(), [ABANDON]);
  assert.ok(main.querySelector('a[href="/cart"]'));
});

test("T-336-33 주소의 결제 번호가 우리 것이 아니면 아무 요청도 보내지 않고, 결제하던 것도 그대로 둔다", async (t) => {
  for (const query of [
    "orderId=../auth/logout%3F",
    "orderId=../../auth/logout%3F",
    "code=PAY_PROCESS_CANCELED&orderId=..%2Fauth%2Flogout%3F",
    "paymentKey=k&orderId=../../notifications/read%3F&amount=39000",
    `paymentKey=k&orderId=${ID}/../x&amount=39000`,
    "orderId=",
  ]) {
    await t.test(query, async (t) => {
      leave();
      const before = saved();
      await show(t, `/payment?${query}`, {});
      assert.deepEqual(paths(), []);
      assert.equal(saved(), before);
      assert.ok(main.querySelector('a[href="/"]'));
    });
  }
  await t.test("다른 결제의 번호", async (t) => {
    leave();
    const before = saved();
    const other = ID.replace("1", "2");
    await show(t, `/payment?code=PAY_PROCESS_CANCELED&orderId=${other}`, {
      [`/api/payments/${other}/abandon`]: () => ({ code: "NOT_FOUND" }),
    });
    assert.equal(saved(), before);
  });
  await t.test("화면을 거치지 않아도 막는다", async (t) => {
    await show(t, "/cart", cartOf());
    const approved = { paymentKey: "k", amount: 1 };
    const wrong = { code: "VALIDATION_ERROR" };
    await assert.rejects(payments.confirmPayment(2, "../x", approved), wrong);
    await assert.rejects(payments.abandonPayment(2, "../x"), wrong);
    assert.deepEqual(paths(), []);
  });
});

test("T-336-34 토스를 기다리는 요청은 서버보다 먼저 끊지 않는다", async (t) => {
  const waits = new WeakMap<AbortSignal, number>();
  t.mock.method(AbortSignal, "timeout", (ms: number) => {
    const { signal } = new AbortController();
    waits.set(signal, ms);
    return signal;
  });
  await show(t, "/cart", {
    ...cartOf(),
    [CONFIRM]: () => ({ data: PAID }),
    [ABANDON]: () => ({ data: null }),
    "/api/orders/7/cancel": () => ({ data: null }),
  });
  await payments.confirmPayment(2, ID, { paymentKey: "k", amount: 39_000 });
  await orders.cancelOrder(2, 7, "r", []);
  await payments.abandonPayment(2, ID);
  assert.deepEqual(
    sent.map(({ signal }) => waits.get(signal!)),
    [65_000, 65_000, 10_000],
  );
});

test("T-336-35 결과를 알기 전에 새로 고쳐도 무엇을 결제하던 것인지 알고, 안 뒤에 정리한다", async (t) => {
  const bought = { requestId: "r", buyerId: 2, items: [] };
  const attempt = {
    requestId: "r",
    broadcastId: 3,
    productId: 9,
    optionId: 90,
    price: 39_000,
    buyerId: 2,
  };
  const keep = () => {
    leave();
    sentOrders.keepSent(bought);
    attempts.keepAttempt(attempt);
  };
  const isKept = () => [
    saved() !== null,
    sentOrders.keptSent(2) !== undefined,
    attempts.keptAttempts(3, 2).length > 0,
  ];
  const offline = () => {
    throw new TypeError("fetch failed");
  };
  await t.test("승인의 답을 못 들었다", async (t) => {
    const path = `/payment?paymentKey=k&orderId=${ID}&amount=39000`;
    keep();
    await t.test("처음", async (t) => {
      hurry(t, 2_000, 0);
      await show(t, path, { [CONFIRM]: offline });
      await settle(300);
      assert.match(main.textContent!, /결제됐는지 확인하지 못했어요/);
      assert.equal(paths().length, 12);
      assert.deepEqual(isKept(), [true, true, true]);
    });
    await t.test("떠난 화면으로 돌아간다", async (t) => {
      await show(t, "/cart", cartOf(KNIT));
      // 뒤로 온 것이 아니다. 결제됐을 수 있으니 그만두지 않는다.
      assert.deepEqual(paths(), []);
      assert.match(main.textContent!, /주문됐는지 확인하지 못했어요/);
    });
    await t.test("새로 고침", async (t) => {
      await show(t, path, { [CONFIRM]: () => ({ data: PAID }) });
      assert.match(main.textContent!, /39,000원 결제했어요/);
      assert.ok(main.querySelector('a[href="/broadcasts/3"]'));
      assert.deepEqual(isKept(), [false, false, false]);
    });
  });
  await t.test("그만둔 답을 못 들었다", async (t) => {
    const path = "/payment?code=PAY_PROCESS_CANCELED";
    keep();
    await t.test("처음", async (t) => {
      hurry(t, 2_000, 0);
      await show(t, path, { [ABANDON]: offline });
      await settle(300);
      // 다른 창에서 결제했을 수 있다. 그만둔 것이 확인돼야 결제하지 않았다고 한다.
      assert.match(main.textContent!, /결제됐는지 확인하지 못했어요/);
      assert.equal(paths().length, 12);
      assert.deepEqual(isKept(), [true, true, true]);
    });
    await t.test("새로 고침", async (t) => {
      await show(t, path, { [ABANDON]: () => ({ data: null }) });
      assert.match(main.textContent!, /결제하지 않았어요/);
      assert.deepEqual(paths(), [ABANDON]);
      assert.deepEqual(isKept(), [false, false, false]);
    });
  });
});

test("T-336-36 다시 물어도 같은 답이면 다시 묻는 버튼을 두지 않는다", async (t) => {
  const path = `/payment?paymentKey=k&orderId=${ID}&amount=`;
  for (const amount of ["abc", "", "0", "-1", "1.5"]) {
    await t.test(`금액이 '${amount}'`, async (t) => {
      leave();
      const before = saved();
      await show(t, path + amount, {});
      assert.deepEqual(paths(), []);
      assert.match(main.textContent!, /주소가 잘못돼 결제하지 않았어요/);
      assert.equal(main.querySelector("button"), null);
      assert.equal(saved(), before);
    });
  }
  await t.test("다른 계정의 결제", async (t) => {
    leave();
    await show(t, path + "39000", {
      [CONFIRM]: () => ({ code: "NOT_FOUND" }),
    });
    assert.match(main.textContent!, /이 계정에서 확인할 수 없는 결제예요/);
    assert.equal(main.querySelector("button"), null);
    assert.deepEqual(paths(), [CONFIRM]);
  });
  await t.test("서버가 값이 잘못됐다고 한다", async (t) => {
    leave();
    await show(t, path + "39000", {
      [CONFIRM]: () => ({ code: "VALIDATION_ERROR" }),
      [ABANDON]: () => ({ data: null }),
    });
    assert.match(main.textContent!, /결제하지 않았어요/);
    assert.deepEqual(paths(), [CONFIRM, ABANDON]);
    assert.equal(saved(), null);
  });
});

test("T-336-37 휴대폰에서 토스로 넘어가지 못하면 다시 누를 수 있고, 넘어가면 돌아올 때 새로 연다", async (t) => {
  const answers = {
    ...cartOf(KNIT),
    [ORDER]: () => ({ data: PENDING }),
    [ABANDON]: () => ({ data: null }),
  };
  const back = Object.assign(new Event("pageshow"), { persisted: true });
  /** 휴대폰에서 결제하기를 누른다. 토스로 넘어가는 요청의 결과는 go가 정한다. */
  const tap = async (t: TestContext, go: (tab: EventTarget) => unknown) => {
    // 앞의 시험이 남긴 것과 섞이지 않게 창의 소식을 따로 듣는다.
    const tab = new EventTarget();
    let reloaded = 0;
    const real = { addEventListener, removeEventListener, location };
    Object.assign(globalThis, {
      addEventListener: tab.addEventListener.bind(tab),
      removeEventListener: tab.removeEventListener.bind(tab),
      location: {
        origin: location.origin,
        pathname: "/cart",
        search: "",
        reload: () => reloaded++,
      },
    });
    t.after(() => Object.assign(globalThis, real));
    t.mock.method(window, "stop", () => {});
    t.mock.getter(navigator, "userAgent", () => "Android");
    hurry(t, 15_000, 50);
    await show(t, "/cart", answers, (request) =>
      request.successUrl
        ? Promise.resolve(go(tab))
        : failWith("INVALID_PARAMETERS"),
    );
    await press(/주문하기/);
    await press(/결제하기/);
    assert.doesNotMatch(page(), /주문이 취소돼요/);
    return () => {
      tab.dispatchEvent(back);
      return reloaded;
    };
  };
  const failed = /주문하지 않았어요. 결제 창에서 결제를 마치지 못했어요/;

  await t.test("토스가 거절했다", async (t) => {
    const comeBack = await tap(t, () => failWith("UNKNOWN"));
    assert.match(main.textContent!, failed);
    assert.deepEqual(paths(), [ORDER, ABANDON]);
    assert.equal(comeBack(), 0);
  });
  await t.test("넘어가지 못하고 멈췄다", async (t) => {
    const comeBack = await tap(t, () => {});
    assert.match(main.textContent!, failed);
    assert.deepEqual(paths(), [ORDER, ABANDON]);
    assert.equal(comeBack(), 0);
  });
  await t.test("넘어갔다가 돌아왔다", async (t) => {
    const comeBack = await tap(t, (tab) => {
      setTimeout(() => tab.dispatchEvent(new Event("pagehide")), 5);
    });
    assert.match(main.textContent!, /주문하는 중/);
    assert.deepEqual(paths(), [ORDER]);
    assert.equal(comeBack(), 1);
    // 결과를 모르는 주문이 다음 시험의 장바구니에 남지 않게 한다.
    sentOrders.dropSent(sentOrders.keptSent(2)!);
    window.sessionStorage.removeItem("openedPayment");
  });
});

test("T-336-38 창을 닫은 뒤 다시 결제할 때 로그인이 풀려 있으면 로그인하라고 하고, 앞의 주문을 되살리지 않는다", async (t) => {
  let member: Answer = { data: jimin };
  const answers = {
    [ME]: () => member,
    [ORDER]: () => ({ data: PENDING }),
    [ABANDON]: () => ({ data: null }),
  };
  await t.test("다시 누른다", async (t) => {
    await show(t, "/broadcasts/3", answers, () => failWith("USER_CANCEL"));
    await press(/구매/);
    await press(/결제하기/);
    assert.match(main.textContent!, /단계 unpaid/);

    member = { code: "UNAUTHORIZED" };
    await press(/결제하기/);
    assert.match(main.textContent!, /단계 login/);
    assert.deepEqual(
      attempts.keptAttempts(3, 2).map(({ buyerId }) => buyerId),
      [null],
    );
    assert.notEqual(
      attempts.keptAttempts(3, 2)[0].requestId,
      sent[0].requestId,
    );
  });
  await t.test("로그인하고 돌아온다", async (t) => {
    member = { data: jimin };
    await show(t, "/broadcasts/3", answers);
    assert.match(main.textContent!, /단계 ask/);
  });
});

test("T-336-32 장바구니에 20가지가 넘게 돌아와 있으면, 줄여야 결제할 수 있다고 알린다", async (t) => {
  const items = Array.from({ length: 21 }, (_, i) => ({
    ...KNIT,
    optionId: i + 1,
  }));
  await show(t, "/cart", cartOf(...items));
  const label = /한 번에 20가지까지 주문할 수 있어요/;
  const button = () =>
    [...main.querySelectorAll("button")].find(({ textContent }) =>
      /주문/.test(textContent!),
    )!;
  assert.match(button().textContent!, label);
  assert.ok(button().disabled);

  await act(async () =>
    main.querySelector<HTMLInputElement>("input[type=checkbox]")!.click(),
  );
  assert.match(button().textContent!, /20가지 780,000원 주문하기/);
  assert.ok(!button().disabled);
});
