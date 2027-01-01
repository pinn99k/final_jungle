import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createRoot } from "react-dom/client";
import { createMemoryRouter, Outlet, RouterProvider } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Member } from "../api/auth";
import type { CartItem } from "../api/cart";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
const jimin: Member = {
  id: 2,
  email: "buyer@example.com",
  nickname: "지민",
  role: "BUYER",
};
const hajun: Member = { ...jimin, id: 5, nickname: "하준" };
const CART = "/api/cart";
const ORDER = "/api/orders";

type Answer = { status: number; data?: unknown; code?: string };
const ok = (data: unknown): Answer => ({ status: 200, data });
const cartOf = (...names: string[]) =>
  ok({
    items: names.map((name, index): CartItem => ({
      optionId: index + 1,
      productId: index + 1,
      name,
      optionName: null,
      imageUrl: "/a.svg",
      price: 39_000,
      stock: 5,
      quantity: 1,
      broadcast: null,
    })),
  });
const JIMINS = cartOf("소프트 니트");
const HAJUNS = cartOf("울 코트", "숏 패딩");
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

let vite: ViteDevServer;
let notifySessionChanged: () => void;
let show: (
  t: TestContext,
  answers: Record<string, () => Answer | Promise<Answer>>,
) => Promise<void>;
/** 서버가 보는 로그인. 이 탭이 아는 회원은 새로 고칠 때까지 지민이다. */
let loggedIn: Member | null;
let asked: string[] = [];

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    sessionStorage: window.sessionStorage,
    HTMLElement: window.HTMLElement,
    HTMLInputElement: window.HTMLInputElement,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
  // 창이 있는 것으로 보고 읽히게, 위에서 창을 만든 뒤에 불러온다.
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const { queryClient } = await vite.ssrLoadModule("/src/api/queries.ts");
  const { MemberProvider } = await vite.ssrLoadModule("/src/auth/member.tsx");
  const { CartLink } = await vite.ssrLoadModule("/src/cart/CartLink.tsx");
  const { CartPage } = await vite.ssrLoadModule("/src/pages/CartPage.tsx");
  const { CheckoutPage } = await vite.ssrLoadModule(
    "/src/pages/CheckoutPage.tsx",
  );
  const { dropCheckout } = await vite.ssrLoadModule("/src/cart/checkout.ts");
  const { dropSent, keptSent } = await vite.ssrLoadModule(
    "/src/cart/sentOrder.ts",
  );
  ({ notifySessionChanged } = await vite.ssrLoadModule(
    "/src/auth/sessionSync.ts",
  ));
  show = async (t, answers) => {
    window.document.cookie = "XSRF-TOKEN=jimin1";
    loggedIn = jimin;
    asked = [];
    t.mock.method(globalThis, "fetch", async (path: string) => {
      asked.push(path);
      const { status, data, code } =
        path === "/api/auth/me"
          ? loggedIn
            ? ok(loggedIn)
            : { status: 401, code: "UNAUTHORIZED" }
          : path === "/api/addresses"
            ? ok([HOME])
            : await answers[path]();
      const body = code
        ? { success: false, data: null, error: { code, message: "막힘" } }
        : { success: true, data, error: null };
      return Response.json(body, { status });
    });
    const router = createMemoryRouter(
      [
        {
          element: h("div", null, h(CartLink), h(Outlet)),
          children: [
            { path: "/cart", element: h(CartPage) },
            { path: "/checkout", element: h(CheckoutPage) },
          ],
        },
      ],
      { initialEntries: ["/cart"] },
    );
    const root = createRoot(main);
    t.after(async () => {
      await act(() => root.unmount());
      queryClient.clear();
      dropCheckout();
      // 답을 모르는 채 끝난 주문이 다음 시험에 남지 않게 한다.
      for (let sent; (sent = keptSent(jimin.id));) dropSent(sent);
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

const settle = (ms = 50) =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, ms)));
/** 다른 탭에서 로그인한 사람이 바뀐다. 로그인할 때마다 토큰도 바뀐다. */
const logIn = (member: Member | null, token: string) => {
  loggedIn = member;
  window.document.cookie = `XSRF-TOKEN=${token}`;
};
/** 가려졌던 탭으로 돌아온다. 장바구니를 다시 묻는다. */
const comeBack = async () => {
  await act(async () =>
    window.dispatchEvent(new window.Event("visibilitychange")),
  );
  await settle();
};
const press = async (label: RegExp) => {
  // 화면이 바뀐 뒤 0.5초 안에 누른 것은 useDoublePress가 막는다.
  await settle(600);
  const button = [...main.querySelectorAll("button")].find(
    ({ textContent, disabled }) => label.test(textContent!) && !disabled,
  );
  assert.ok(button, `${label} 버튼이 없음: ${main.textContent}`);
  await act(async () => button.click());
};
const badge = () =>
  main.querySelector('a[href="/cart"]')!.getAttribute("aria-label");

function assertShowsJimins() {
  assert.match(main.textContent!, /소프트 니트/);
  assert.equal(badge(), "장바구니, 1가지 담음");
}
function assertHidden(guide: RegExp) {
  assert.doesNotMatch(main.textContent!, /소프트 니트|울 코트|숏 패딩/);
  assert.equal(badge(), "장바구니");
  assert.match(main.textContent!, guide);
}
const CHANGED = /로그인한 계정이 바뀌었어요.*새로 고치기/;

test("T-205-31 다른 탭의 소식을 못 받아도, 돌아왔을 때 계정이 바뀌었으면 묻지 않고 장바구니와 수를 숨긴다", async (t) => {
  let cart = JIMINS;
  await show(t, { [CART]: () => cart });
  assertShowsJimins();

  cart = HAJUNS;
  logIn(hajun, "hajun1");
  asked = [];
  await comeBack();
  assertHidden(CHANGED);
  assert.ok(!asked.includes(CART));

  // 지민으로 다시 로그인해도, 새로 고치기 전에는 끝난 세션이다.
  logIn(jimin, "jimin2");
  asked = [];
  await comeBack();
  assertHidden(CHANGED);
  assert.deepEqual(asked, []);
});

test("T-205-31 다른 탭의 소식을 받으면 돌아오기 전에도 숨긴다", async (t) => {
  await show(t, { [CART]: () => JIMINS });
  assertShowsJimins();

  logIn(hajun, "hajun1");
  await act(async () => notifySessionChanged());
  await settle();
  assertHidden(CHANGED);
});

test("T-205-31 같은 계정으로 다시 로그인했어도 앞 세션의 장바구니는 숨긴다", async (t) => {
  await show(t, { [CART]: () => JIMINS });
  logIn(jimin, "jimin2");
  asked = [];
  await comeBack();
  assertHidden(CHANGED);
  assert.ok(!asked.includes(CART));
});

test("T-205-31 묻는 사이에 바뀌었다가 돌아오면, 늦게 온 다른 계정의 장바구니를 버린다", async (t) => {
  let reply!: (answer: Answer) => void;
  let cart: () => Answer | Promise<Answer> = () => JIMINS;
  await show(t, { [CART]: () => cart() });

  cart = () => new Promise((resolve) => (reply = resolve));
  await comeBack();
  logIn(hajun, "hajun1");
  logIn(jimin, "jimin2");
  await act(async () => reply(HAJUNS));
  await settle();
  assertHidden(CHANGED);
});

test("T-205-31 로그인이 풀렸으면 숨기고 다시 로그인하라고 한다", async (t) => {
  await show(t, { [CART]: () => JIMINS });
  loggedIn = null;
  await comeBack();
  assertHidden(/다시 로그인해 주세요.*로그인/);
});

test("T-205-31 주문됐는지 모르는 채 로그인이 풀리면, 샀는지 모른다고 한다", async (t) => {
  await show(t, {
    [CART]: () => JIMINS,
    [ORDER]: () => ({ status: 500, code: "INTERNAL_ERROR" }),
  });
  await press(/주문하기/);
  await settle();
  await press(/결제하기/);
  await settle();
  assert.match(main.textContent!, /주문됐는지 확인하지 못했어요/);

  loggedIn = null;
  await comeBack();
  assertHidden(/로그인이 풀려서 주문됐는지 확인하지 못했어요/);
});

test("T-205-31 주문하는 사이에 숨겨지면, 알리지 못한 답을 잊지 않는다", async (t) => {
  let reply!: (answer: Answer) => void;
  await show(t, {
    [CART]: () => JIMINS,
    [ORDER]: () => new Promise((resolve) => (reply = resolve)),
  });
  await press(/주문하기/);
  await settle();
  await press(/결제하기/);
  await settle();
  logIn(hajun, "hajun1");
  await act(async () => notifySessionChanged());
  await settle();
  await act(async () =>
    reply(ok({ orderId: 1, totalAmount: 39_000, orderedAt: "2026-12-30" })),
  );
  await settle();
  assertHidden(CHANGED);
  assert.match(window.sessionStorage.getItem("cartOrders")!, /"buyerId":2/);
});

test("T-205-31 인터넷이 잠깐 끊긴 것으로는 숨기지 않는다", async (t) => {
  let cart: Answer = JIMINS;
  await show(t, { [CART]: () => cart });
  cart = { status: 429, code: "TOO_MANY_REQUESTS" };
  await comeBack();
  assertShowsJimins();
});
