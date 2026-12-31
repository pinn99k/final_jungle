import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h, type ReactElement } from "react";
import { createRoot } from "react-dom/client";
import {
  createMemoryRouter,
  Outlet,
  RouterProvider,
  useLocation,
} from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Member, Role } from "../api/auth";
import type { ProductDetail } from "../api/products";
import type { WishItem } from "../api/wishes";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;

const buyer: Member = {
  id: 2,
  email: "buyer@example.com",
  nickname: "지민",
  role: "BUYER",
};
const otherBuyer: Member = { ...buyer, id: 5, nickname: "하준" };
const memberOf = (role: Role): Member => ({
  id: 10,
  email: `${role.toLowerCase()}@example.com`,
  nickname: role,
  role,
});

type Answer = {
  status: number;
  data?: unknown;
  code?: string;
  message?: string;
};
const ok = (data: unknown = null): Answer => ({ status: 200, data });

const sampleProduct: ProductDetail = {
  id: 101,
  name: "캐시미어 니트",
  imageUrl: "/knit.svg",
  extraImageUrls: [],
  price: 45_000,
  companyId: 3,
  companyNickname: "포근상점",
  soldOut: false,
  origin: null,
  description: null,
  features: [],
  notices: [],
  broadcasts: [],
  options: [{ id: 1, color: null, size: null, stock: 5 }],
};

const sampleWishes: WishItem[] = [
  {
    productId: 101,
    name: "캐시미어 니트",
    imageUrl: "/knit.svg",
    companyNickname: "포근상점",
    currentPrice: 45_000,
    wishedPrice: 50_000,
    priceDrop: 5_000,
    soldOut: false,
    wishedAt: "2026-12-31T02:00:00Z",
  },
  {
    productId: 102,
    name: "울 코트",
    imageUrl: "/coat.svg",
    companyNickname: "포근상점",
    currentPrice: 120_000,
    wishedPrice: 110_000,
    priceDrop: 0,
    soldOut: true,
    wishedAt: "2026-12-31T01:00:00Z",
  },
];

let vite: ViteDevServer;
let notifySessionChanged: () => void;
let ProductCard: typeof import("../products/ProductCard").ProductCard;
let ProductActions: typeof import("../cart/ProductActions").ProductActions;
let WishesPage: typeof import("../pages/WishesPage").WishesPage;
let WishBar: typeof import("./WishBar").WishBar;
let useAddToCart: typeof import("../cart/useAddToCart").useAddToCart;

let loggedIn: Member | null;
let calls: { method: string; path: string }[] = [];
let mount: (
  t: TestContext,
  options: {
    member: Member | null;
    initialPath?: string;
    page: ReactElement;
    handlers?: Record<string, (method: string) => Answer | Promise<Answer>>;
  },
) => Promise<() => Promise<void>>;

const settle = (ms = 40) =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, ms)));

function LoginProbe() {
  const { state } = useLocation();
  return h("div", { "data-testid": "login-probe" }, JSON.stringify(state));
}

function ProductDetailProbe() {
  const cart = useAddToCart();
  return h(ProductActions, { product: sampleProduct, cart });
}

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

  const { QueryClientProvider } = await import("@tanstack/react-query");
  const { queryClient } = await vite.ssrLoadModule("/src/api/queries.ts");
  const { MemberProvider } = await vite.ssrLoadModule("/src/auth/member.tsx");
  ({ ProductCard } = await vite.ssrLoadModule("/src/products/ProductCard.tsx"));
  ({ ProductActions } = await vite.ssrLoadModule(
    "/src/cart/ProductActions.tsx",
  ));
  ({ WishesPage } = await vite.ssrLoadModule("/src/pages/WishesPage.tsx"));
  ({ WishBar } = await vite.ssrLoadModule("/src/wish/WishBar.tsx"));
  ({ useAddToCart } = await vite.ssrLoadModule("/src/cart/useAddToCart.ts"));
  ({ notifySessionChanged } = await vite.ssrLoadModule(
    "/src/auth/sessionSync.ts",
  ));

  mount = async (t, { member, initialPath = "/shop", page, handlers = {} }) => {
    window.document.cookie = "XSRF-TOKEN=tok1";
    loggedIn = member;
    calls = [];
    t.mock.method(
      globalThis,
      "fetch",
      async (path: string, init?: RequestInit) => {
        const method = init?.method ?? "GET";
        calls.push({ method, path });
        let answer: Answer;
        if (path === "/api/auth/me") {
          answer = loggedIn
            ? ok(loggedIn)
            : { status: 401, code: "UNAUTHORIZED" };
        } else {
          const handler = handlers[`${method} ${path}`] ?? handlers[path];
          assert.ok(handler, `예상치 못한 요청: ${method} ${path}`);
          answer = await handler(method);
        }
        const body = answer.code
          ? {
              success: false,
              data: null,
              error: { code: answer.code, message: answer.message ?? "오류" },
            }
          : { success: true, data: answer.data ?? null, error: null };
        return Response.json(body, { status: answer.status });
      },
    );

    const router = createMemoryRouter(
      [
        {
          element: h("div", null, h(Outlet), h(WishBar)),
          children: [
            { path: "/shop", element: page },
            { path: "/products/:id", element: page },
            { path: "/wishes", element: h(WishesPage) },
            { path: "/login", element: h(LoginProbe) },
          ],
        },
      ],
      { initialEntries: [initialPath] },
    );

    const root = createRoot(main);
    let mounted = true;
    const cleanup = async () => {
      if (!mounted) return;
      mounted = false;
      await act(() => root.unmount());
      queryClient.clear();
    };
    t.after(cleanup);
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
    return cleanup;
  };
});

after(async () => {
  await vite?.close();
  window.close();
});

const heartButton = () =>
  main.querySelector('button[aria-label*="찜"]') as HTMLButtonElement | null;

test("T-354-8 소비자가 카드 하트를 누르면 낙관적으로 바뀌고 링크 이동 없이 요청이 순서대로 간다", async (t) => {
  let resolvePut!: (answer: Answer) => void;
  const order: string[] = [];

  await mount(t, {
    member: buyer,
    initialPath: "/shop",
    page: h(ProductCard, {
      product: {
        id: 101,
        name: "캐시미어 니트",
        imageUrl: "/knit.svg",
        price: 45_000,
        soldOut: false,
      },
      to: "/products/101",
      seller: "포근상점",
    }),
    handlers: {
      "GET /api/wishes/ids": () => ok({ productIds: [] }),
      "PUT /api/wishes/101": () => {
        order.push("PUT:start");
        return new Promise<Answer>((resolve) => {
          resolvePut = (answer) => {
            order.push("PUT:end");
            resolve(answer);
          };
        });
      },
      "DELETE /api/wishes/101": () => {
        order.push("DELETE");
        return ok();
      },
    },
  });

  const button = heartButton();
  assert.ok(button, "하트 버튼이 있어야 함");
  assert.equal(button.closest("a"), null, "Link 안에 button이 중첩되면 안 됨");
  assert.equal(button.getAttribute("aria-pressed"), "false");

  // 빠르게 찜 -> 해제 연속 클릭
  await act(async () => button.click());
  assert.equal(button.getAttribute("aria-pressed"), "true");
  await act(async () => button.click());
  assert.equal(button.getAttribute("aria-pressed"), "false");

  // PUT이 끝나기 전에 DELETE가 먼저 나가지 않는다.
  assert.deepEqual(order, ["PUT:start"]);
  await act(async () => resolvePut(ok()));
  await settle();
  assert.deepEqual(order, ["PUT:start", "PUT:end", "DELETE"]);
  assert.equal(button.getAttribute("aria-pressed"), "false");
});

test("T-354-8 상품 상세 하트는 숫자를 숨기고, 실패 시 상태를 되돌리며 500개 초과 시 찜 목록 링크를 안내한다", async (t) => {
  await mount(t, {
    member: buyer,
    initialPath: "/products/101",
    page: h(ProductDetailProbe),
    handlers: {
      "GET /api/wishes/ids": () => ok({ productIds: [] }),
      "PUT /api/wishes/101": () => ({
        status: 400,
        code: "WISH_LIMIT_EXCEEDED",
        message: "최대 500개까지 찜할 수 있어요. 찜한 상품에서 정리해 주세요.",
      }),
    },
  });

  const button = heartButton();
  assert.ok(button, "상품 상세에 하트 버튼이 있어야 함");
  assert.equal(button.textContent?.trim(), "", "하트 옆 숫자를 숨겨야 함");

  await act(async () => button.click());
  await settle();

  assert.equal(
    button.getAttribute("aria-pressed"),
    "false",
    "실패 시 낙관적 업데이트를 원래대로 되돌려야 함",
  );
  assert.match(main.textContent!, /최대 500개까지 찜할 수 있어요/);
  const link = main.querySelector('a[href="/wishes"]');
  assert.ok(link, "500개 초과 시 찜한 상품 보기 링크가 있어야 함");
});

test("T-354-9 비로그인은 하트를 누르면 로그인 안내 바가 뜨고 원래 화면 주소를 넘긴다", async (t) => {
  await mount(t, {
    member: null,
    initialPath: "/shop",
    page: h(ProductCard, {
      product: {
        id: 101,
        name: "캐시미어 니트",
        imageUrl: "/knit.svg",
        price: 45_000,
        soldOut: false,
      },
      to: "/products/101",
    }),
  });

  const button = heartButton();
  assert.ok(button, "비로그인도 하트 버튼을 볼 수 있어야 함");
  await act(async () => button.click());
  await settle();

  assert.match(main.textContent!, /로그인하면 찜할 수 있어요/);
  assert.equal(
    calls.some(({ path }) => path.startsWith("/api/wishes")),
    false,
    "비로그인 클릭 시 찜 API를 호출하지 않는다",
  );
  const loginLink = main.querySelector('a[href="/login"]') as HTMLAnchorElement;
  assert.ok(loginLink, "로그인 링크가 있어야 함");
  // Bar는 뜬 직후 0.5초 동안 실수 연타를 막는다(useDoublePress).
  await settle(600);
  await act(async () => loginLink.click());
  await settle();
  assert.match(
    main.querySelector('[data-testid="login-probe"]')!.textContent!,
    /"from":"\/shop"/,
  );
});

test("T-354-9 비소비자(COMPANY, SHOWHOST, ADMIN)에게는 하트 버튼을 숨긴다", async (t) => {
  for (const role of ["COMPANY", "SHOWHOST", "ADMIN"] as const) {
    const unmount = await mount(t, {
      member: memberOf(role),
      initialPath: "/products/101",
      page: h(
        "div",
        null,
        h(ProductCard, {
          product: {
            id: 101,
            name: "캐시미어 니트",
            imageUrl: "/knit.svg",
            price: 45_000,
            soldOut: false,
          },
          to: "/products/101",
        }),
        h(ProductDetailProbe),
      ),
    });
    assert.equal(heartButton(), null, `${role}에게는 하트가 숨겨져야 함`);
    await unmount();
  }
});

test("T-354-10 찜 목록에서 가격 인하와 품절을 보이고, 하트를 풀어도 흐린 채 남았다가 다시 누르면 복구된다", async (t) => {
  await mount(t, {
    member: buyer,
    initialPath: "/wishes",
    page: h(WishesPage),
    handlers: {
      "GET /api/wishes": () => ok({ items: sampleWishes }),
      "GET /api/wishes/ids": () => ok({ productIds: [101, 102] }),
      "DELETE /api/wishes/101": () => ok(),
      "PUT /api/wishes/101": () => ok(),
    },
  });

  assert.match(main.textContent!, /캐시미어 니트/);
  assert.match(main.textContent!, /찜한 뒤 5,000원 내렸어요/);
  assert.match(main.textContent!, /울 코트/);
  assert.match(main.textContent!, /품절/);
  assert.equal(
    main.querySelectorAll("ul > li").length,
    2,
    "찜한 상품 2개가 카드 목록에 보여야 함",
  );

  // 첫 번째 카드 하트 해제 -> 카드가 사라지지 않고 빈 하트 + 흐린 상태로 남는다.
  const firstHeart = main.querySelector(
    'button[aria-label*="캐시미어 니트"]',
  ) as HTMLButtonElement;
  assert.equal(firstHeart.getAttribute("aria-pressed"), "true");
  await act(async () => firstHeart.click());
  await settle();

  assert.equal(
    main.querySelectorAll("ul > li").length,
    2,
    "해제해도 카드가 즉시 사라지지 않아야 함",
  );
  assert.equal(firstHeart.getAttribute("aria-pressed"), "false");
  const firstLink = main.querySelector('a[href="/products/101"]')!;
  assert.match(firstLink.className, /opacity-50/);

  // 다시 누르면 복구되고, 재찜 이후에는 이전 가격 인하 문구를 숨긴다.
  await act(async () => firstHeart.click());
  await settle();
  assert.equal(firstHeart.getAttribute("aria-pressed"), "true");
  assert.doesNotMatch(firstLink.className, /opacity-50/);
  assert.doesNotMatch(main.textContent!, /찜한 뒤 5,000원 내렸어요/);
});

test("T-354-10 찜 목록이 비면 빈 상태 안내를 보이고, 다른 탭에서 계정이 바뀌면 이전 찜 목록을 숨긴다", async (t) => {
  const unmountEmpty = await mount(t, {
    member: buyer,
    initialPath: "/wishes",
    page: h(WishesPage),
    handlers: {
      "GET /api/wishes": () => ok({ items: [] }),
      "GET /api/wishes/ids": () => ok({ productIds: [] }),
    },
  });
  assert.match(main.textContent!, /아직 찜한 상품이 없어요/);
  await unmountEmpty();

  await mount(t, {
    member: buyer,
    initialPath: "/wishes",
    page: h(WishesPage),
    handlers: {
      "GET /api/wishes": () => ok({ items: sampleWishes }),
      "GET /api/wishes/ids": () => ok({ productIds: [101, 102] }),
    },
  });
  assert.match(main.textContent!, /캐시미어 니트/);

  loggedIn = otherBuyer;
  window.document.cookie = "XSRF-TOKEN=tok2";
  await act(async () => notifySessionChanged());
  await settle();

  assert.doesNotMatch(main.textContent!, /캐시미어 니트|울 코트/);
  assert.match(main.textContent!, /로그인한 계정이 바뀌었어요/);
});
