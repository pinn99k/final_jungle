import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h, type ReactElement } from "react";
import { createRoot } from "react-dom/client";
import {
  createMemoryRouter,
  Link,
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
    ResizeObserver: class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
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
  await settle(0);
  assert.equal(button.getAttribute("aria-pressed"), "true");
  await act(async () => button.click());
  await settle(0);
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
  const serverIds = new Set([101, 102]);
  await mount(t, {
    member: buyer,
    initialPath: "/wishes",
    page: h(WishesPage),
    handlers: {
      "GET /api/wishes": () => ok({ items: sampleWishes }),
      "GET /api/wishes/ids": () => ok({ productIds: [...serverIds] }),
      "DELETE /api/wishes/101": () => {
        serverIds.delete(101);
        return ok();
      },
      "PUT /api/wishes/101": () => {
        serverIds.add(101);
        return ok();
      },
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

test("T-354-8 초기 찜 ID 조회가 끝나기 전에 하트를 눌러도 기존 찜 ID가 유실되지 않는다", async (t) => {
  let getIdsCalls = 0;
  const serverIds = new Set([200]);

  await mount(t, {
    member: buyer,
    initialPath: "/shop",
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
      h(ProductCard, {
        product: {
          id: 200,
          name: "울 코트",
          imageUrl: "/coat.svg",
          price: 120_000,
          soldOut: false,
        },
        to: "/products/200",
      }),
    ),
    handlers: {
      "GET /api/wishes/ids": () => {
        getIdsCalls++;
        if (getIdsCalls === 1) {
          // 첫 초기 조회는 클릭 전까지 응답이 도착하지 않는 느린 상태를 흉내 낸다.
          return new Promise<Answer>(() => {});
        }
        return ok({ productIds: [...serverIds] });
      },
      "PUT /api/wishes/101": () => {
        serverIds.add(101);
        return ok();
      },
    },
  });

  const knitHeart = main.querySelector(
    'button[aria-label*="캐시미어 니트"]',
  ) as HTMLButtonElement;
  const coatHeart = main.querySelector(
    'button[aria-label*="울 코트"]',
  ) as HTMLButtonElement;

  await act(async () => knitHeart.click());
  await settle();

  assert.equal(knitHeart.getAttribute("aria-pressed"), "true");
  assert.equal(
    coatHeart.getAttribute("aria-pressed"),
    "true",
    "초기 조회 중 클릭 뒤에도 기존 찜 ID(200)가 서버와 동기화되어야 함",
  );
});

test("T-354-8 3연타 중 첫 요청이 실패해도 마지막 요청이 성공하면 서버 상태와 일치한다", async (t) => {
  const serverIds = new Set<number>();
  let putCount = 0;
  let resolveFirstPut!: (answer: Answer) => void;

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
    }),
    handlers: {
      "GET /api/wishes/ids": () => ok({ productIds: [...serverIds] }),
      "PUT /api/wishes/101": () => {
        putCount++;
        if (putCount === 1) {
          return new Promise<Answer>((resolve) => {
            resolveFirstPut = resolve;
          });
        }
        serverIds.add(101);
        return ok();
      },
      "DELETE /api/wishes/101": () => {
        serverIds.delete(101);
        return ok();
      },
    },
  });

  const button = heartButton()!;
  // 첫 PUT이 진행 중일 때 DELETE -> PUT을 연타한다. TanStack Query notifyManager 배치가 반영되도록 틱을 비운다.
  await act(async () => button.click());
  await settle(0);
  assert.equal(button.getAttribute("aria-pressed"), "true");
  await act(async () => button.click());
  await settle(0);
  assert.equal(button.getAttribute("aria-pressed"), "false");
  await act(async () => button.click());
  await settle(0);
  assert.equal(button.getAttribute("aria-pressed"), "true");

  // 첫 PUT이 500으로 실패해도 뒤이은 DELETE -> PUT 완료 뒤 서버 상태(true)와 일치한다.
  await act(async () =>
    resolveFirstPut({
      status: 500,
      code: "INTERNAL_ERROR",
      message: "일시 오류",
    }),
  );
  await settle(100);

  assert.equal(
    button.getAttribute("aria-pressed"),
    "true",
    "3번째 PUT이 성공했으므로 최종 하트는 채워진 상태여야 함",
  );
  assert.doesNotMatch(
    main.textContent!,
    /찜을 반영하지 못했어요/,
    "마지막 요청이 성공하면 이전 실패 오류 띠가 남지 않아야 함",
  );
});

test("T-354-10 세션이 끝난 상태(FORBIDDEN/UNAUTHORIZED)에서 하트를 누르면 서버 요청 없이 안내 바를 띄운다", async (t) => {
  const unmountForbidden = await mount(t, {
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
    }),
    handlers: {
      "GET /api/wishes/ids": () => ok({ productIds: [101] }),
    },
  });

  // 다른 탭에서 계정이 바뀜(FORBIDDEN) -> 하트 클릭 시 PUT/DELETE 미호출 + 안내 바
  loggedIn = otherBuyer;
  window.document.cookie = "XSRF-TOKEN=tok2";
  await act(async () => notifySessionChanged());
  await settle();
  calls = [];

  await act(async () => heartButton()!.click());
  await settle();
  assert.equal(
    calls.some(({ path }) => path.startsWith("/api/wishes/101")),
    false,
    "FORBIDDEN lost 상태에서 찜 변경 요청을 보내면 안 됨",
  );
  assert.match(
    main.textContent!,
    /다른 탭에서 계정이 바뀌어 반영하지 않았어요/,
  );
  await unmountForbidden();

  // 세션이 로그아웃으로 풀린 상태(UNAUTHORIZED) -> 하트 클릭 시 PUT/DELETE 미호출 + 로그인 바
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
    }),
    handlers: {
      "GET /api/wishes/ids": () => ok({ productIds: [101] }),
    },
  });
  loggedIn = null;
  await act(async () =>
    window.dispatchEvent(new window.Event("visibilitychange")),
  );
  await settle();
  calls = [];

  await act(async () => heartButton()!.click());
  await settle();
  assert.equal(
    calls.some(({ path }) => path.startsWith("/api/wishes/101")),
    false,
    "UNAUTHORIZED lost 상태에서 찜 변경 요청을 보내면 안 됨",
  );
  assert.match(main.textContent!, /로그인하면 찜할 수 있어요/);
});

test("T-354-8 상품 카드를 20개 렌더링해도 세션 리스너(BroadcastChannel/storage)가 카드 수만큼 늘지 않는다", async (t) => {
  let channelOpens = 0;
  let storageAdds = 0;
  const originalBC = globalThis.BroadcastChannel;
  const originalAdd = window.addEventListener.bind(window);

  class CountingChannel {
    onmessage: ((event: MessageEvent) => void) | null = null;
    constructor(name: string) {
      if (name === "tcomuse-auth") channelOpens++;
    }
    postMessage() {}
    close() {}
  }

  Object.defineProperty(globalThis, "BroadcastChannel", {
    value: CountingChannel,
    configurable: true,
    writable: true,
  });
  t.after(() => {
    Object.defineProperty(globalThis, "BroadcastChannel", {
      value: originalBC,
      configurable: true,
      writable: true,
    });
  });

  t.mock.method(
    window,
    "addEventListener",
    (
      type: string,
      listener: EventListenerOrEventListenerObject,
      options?: boolean | AddEventListenerOptions,
    ) => {
      if (type === "storage") storageAdds++;
      return originalAdd(type, listener, options);
    },
  );

  const cards = Array.from({ length: 20 }, (_, i) =>
    h(ProductCard, {
      key: i + 1,
      product: {
        id: i + 1,
        name: `상품 ${i + 1}`,
        imageUrl: "/a.svg",
        price: 10_000,
        soldOut: false,
      },
      to: `/products/${i + 1}`,
    }),
  );

  await mount(t, {
    member: buyer,
    initialPath: "/shop",
    page: h("div", null, ...cards),
    handlers: {
      "GET /api/wishes/ids": () => ok({ productIds: [1, 2] }),
    },
  });

  assert.equal(
    main.querySelectorAll('button[aria-label*="찜"]').length,
    20,
    "20개 카드 모두 하트 버튼이 렌더링되어야 함",
  );
  // MemberProvider(nickname + session) + WishBar(session)만 등록되고 카드 수(20개)에 비례해 늘지 않는다.
  assert.ok(
    channelOpens <= 2,
    `tcomuse-auth BroadcastChannel이 카드 수만큼 늘면 안 됨 (실제: ${channelOpens})`,
  );
  assert.ok(
    storageAdds <= 3,
    `storage 리스너가 카드 수만큼 늘면 안 됨 (실제: ${storageAdds})`,
  );
});

test("T-354-10 찜 0개에서 찜 클릭 후 PUT 완료 전에 /wishes로 이동해도 저장 완료 뒤 목록이 갱신되고, 해제 카드는 유지된다", async (t) => {
  const serverItems: WishItem[] = [];
  let resolvePut!: () => void;

  const unmountEmpty = await mount(t, {
    member: buyer,
    initialPath: "/shop",
    page: h(
      "div",
      null,
      h(Link, { to: "/wishes" }, "찜한 상품으로"),
      h(ProductCard, {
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
    ),
    handlers: {
      "GET /api/wishes/ids": () =>
        ok({ productIds: serverItems.map((item) => item.productId) }),
      "GET /api/wishes": () => ok({ items: [...serverItems] }),
      "PUT /api/wishes/101": () =>
        new Promise<Answer>((resolve) => {
          resolvePut = () => {
            serverItems.unshift({
              ...sampleWishes[0],
              wishedPrice: 45_000,
              priceDrop: 0,
            });
            resolve(ok());
          };
        }),
    },
  });

  // PUT이 끝나기 전에 /wishes로 진입 -> 빈 목록을 먼저 받는다.
  await act(async () => heartButton()!.click());
  await settle(0);
  const goWishes = main.querySelector('a[href="/wishes"]') as HTMLAnchorElement;
  await act(async () => goWishes.click());
  await settle();
  assert.match(main.textContent!, /아직 찜한 상품이 없어요/);

  // 뒤이어 PUT이 성공하면 /wishes가 자동으로 다시 읽어 새 상품을 보여 준다.
  await act(async () => resolvePut());
  await settle();
  assert.match(main.textContent!, /캐시미어 니트/);
  assert.equal(heartButton()!.getAttribute("aria-pressed"), "true");
  await unmountEmpty();

  // /wishes에서 이미 해제해 둔 카드(102)가 있을 때 다른 상품 PUT(101)이 완료돼 재조회돼도 해제 카드는 흐린 채 유지된다.
  const mixedItems: WishItem[] = [sampleWishes[1]];
  let resolveSecondPut!: () => void;

  await mount(t, {
    member: buyer,
    initialPath: "/shop",
    page: h(
      "div",
      null,
      h(Link, { to: "/wishes" }, "찜한 상품으로"),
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
    ),
    handlers: {
      "GET /api/wishes/ids": () =>
        ok({ productIds: mixedItems.map((item) => item.productId) }),
      "GET /api/wishes": () => ok({ items: [...mixedItems] }),
      "PUT /api/wishes/101": () =>
        new Promise<Answer>((resolve) => {
          resolveSecondPut = () => {
            mixedItems.unshift({
              ...sampleWishes[0],
              wishedPrice: 45_000,
              priceDrop: 0,
            });
            resolve(ok());
          };
        }),
      "DELETE /api/wishes/102": () => {
        const index = mixedItems.findIndex((item) => item.productId === 102);
        if (index >= 0) mixedItems.splice(index, 1);
        return ok();
      },
    },
  });

  await act(async () => heartButton()!.click());
  await settle(0);
  await act(async () =>
    (main.querySelector('a[href="/wishes"]') as HTMLAnchorElement).click(),
  );
  await settle();
  const coatHeart = main.querySelector(
    'button[aria-label*="울 코트"]',
  ) as HTMLButtonElement;
  await act(async () => coatHeart.click());
  await settle(0);

  await act(async () => resolveSecondPut());
  await settle();

  assert.match(main.textContent!, /캐시미어 니트/);
  assert.match(main.textContent!, /울 코트/);
  assert.equal(
    main
      .querySelector('button[aria-label*="캐시미어 니트"]')!
      .getAttribute("aria-pressed"),
    "true",
  );
  assert.equal(
    main
      .querySelector('button[aria-label*="울 코트"]')!
      .getAttribute("aria-pressed"),
    "false",
  );
  assert.match(
    main.querySelector('a[href="/products/102"]')!.className,
    /opacity-50/,
  );
});

test("T-354-10 /wishes에서 지연 DELETE 응답 전에 다시 찜을 눌러도 성공·실패 모두 이전 가격 인하 문구가 사라진다", async (t) => {
  // 1) DELETE(지연 성공) -> 응답 전 PUT(지연 성공): 채워진 하트 + 이전 5,000원 인하 문구 제거
  let currentItem: WishItem | null = { ...sampleWishes[0] };
  let resolveDelete!: () => void;
  let resolvePut!: () => void;

  const unmountBothOk = await mount(t, {
    member: buyer,
    initialPath: "/wishes",
    page: h(WishesPage),
    handlers: {
      "GET /api/wishes": () => ok({ items: currentItem ? [currentItem] : [] }),
      "GET /api/wishes/ids": () =>
        ok({ productIds: currentItem ? [currentItem.productId] : [] }),
      "DELETE /api/wishes/101": () =>
        new Promise<Answer>((resolve) => {
          resolveDelete = () => {
            currentItem = null;
            resolve(ok());
          };
        }),
      "PUT /api/wishes/101": () =>
        new Promise<Answer>((resolve) => {
          resolvePut = () => {
            currentItem = {
              ...sampleWishes[0],
              wishedPrice: 45_000,
              priceDrop: 0,
            };
            resolve(ok());
          };
        }),
    },
  });

  assert.match(main.textContent!, /찜한 뒤 5,000원 내렸어요/);
  const heart = heartButton()!;
  await act(async () => heart.click());
  await settle(0);
  assert.equal(heart.getAttribute("aria-pressed"), "false");

  // DELETE 응답이 오기 전에 즉시 다시 찜(PUT) 클릭
  await act(async () => heart.click());
  await settle(0);
  assert.equal(heart.getAttribute("aria-pressed"), "true");

  await act(async () => resolveDelete());
  await settle();
  await act(async () => resolvePut());
  await settle();

  assert.equal(heart.getAttribute("aria-pressed"), "true");
  assert.doesNotMatch(
    main.querySelector('a[href="/products/101"]')!.className,
    /opacity-50/,
  );
  assert.doesNotMatch(
    main.textContent!,
    /찜한 뒤 5,000원 내렸어요/,
    "DELETE 후 재찜이 완료되면 새 기준가(45,000원)로 이전 인하 문구가 사라져야 함",
  );
  await unmountBothOk();

  // 2) DELETE(지연 성공) -> 응답 전 PUT(실패 500): 빈 하트(흐린 상태) + 이전 5,000원 인하 문구 제거
  let failCaseItem: WishItem | null = { ...sampleWishes[0] };
  let resolveDeleteFailCase!: () => void;

  await mount(t, {
    member: buyer,
    initialPath: "/wishes",
    page: h(WishesPage),
    handlers: {
      "GET /api/wishes": () =>
        ok({ items: failCaseItem ? [failCaseItem] : [] }),
      "GET /api/wishes/ids": () =>
        ok({ productIds: failCaseItem ? [failCaseItem.productId] : [] }),
      "DELETE /api/wishes/101": () =>
        new Promise<Answer>((resolve) => {
          resolveDeleteFailCase = () => {
            failCaseItem = null;
            resolve(ok());
          };
        }),
      "PUT /api/wishes/101": () => ({
        status: 500,
        code: "INTERNAL_ERROR",
        message: "일시 오류",
      }),
    },
  });

  assert.match(main.textContent!, /찜한 뒤 5,000원 내렸어요/);
  const heart2 = heartButton()!;
  await act(async () => heart2.click());
  await settle(0);
  await act(async () => heart2.click());
  await settle(0);

  await act(async () => resolveDeleteFailCase());
  await settle();

  assert.equal(heart2.getAttribute("aria-pressed"), "false");
  assert.match(
    main.querySelector('a[href="/products/101"]')!.className,
    /opacity-50/,
  );
  assert.doesNotMatch(
    main.textContent!,
    /찜한 뒤 5,000원 내렸어요/,
    "DELETE 성공 뒤 PUT이 실패해도 이미 해제됐으므로 이전 인하 문구가 사라져야 함",
  );
});

test("T-354-10 첫 /wishes GET 응답이 PUT 완료보다 늦게 도착해도 빈 목록에 멈추지 않고 새 상품이 표시된다", async (t) => {
  const serverItems: WishItem[] = [];
  let getWishesCount = 0;
  let resolvePut!: () => void;
  let resolveFirstGet!: () => void;

  await mount(t, {
    member: buyer,
    initialPath: "/shop",
    page: h(
      "div",
      null,
      h(Link, { to: "/wishes" }, "찜한 상품으로"),
      h(ProductCard, {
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
    ),
    handlers: {
      "GET /api/wishes/ids": () =>
        ok({ productIds: serverItems.map((item) => item.productId) }),
      "GET /api/wishes": () => {
        getWishesCount++;
        if (getWishesCount === 1) {
          // 저장 전 빈 목록을 읽고 응답만 지연된 첫 GET을 흉내 낸다.
          return new Promise<Answer>((resolve) => {
            resolveFirstGet = () => resolve(ok({ items: [] }));
          });
        }
        return ok({ items: [...serverItems] });
      },
      "PUT /api/wishes/101": () =>
        new Promise<Answer>((resolve) => {
          resolvePut = () => {
            serverItems.unshift({
              ...sampleWishes[0],
              wishedPrice: 45_000,
              priceDrop: 0,
            });
            resolve(ok());
          };
        }),
    },
  });

  // 1) 찜 0개에서 하트 클릭(PUT 지연) -> 바로 /wishes 진입(첫 GET 시작, 아직 응답 전)
  await act(async () => heartButton()!.click());
  await settle(0);
  await act(async () =>
    (main.querySelector('a[href="/wishes"]') as HTMLAnchorElement).click(),
  );
  await settle();
  assert.equal(getWishesCount, 1, "첫 GET /api/wishes가 시작되어 있어야 함");

  // 2) 첫 GET이 아직 응답하기 전에 PUT이 먼저 성공 완료
  await act(async () => resolvePut());
  await settle();

  // 3) 뒤늦게 첫 GET이 빈 배열 []로 응답해도, 취소되어 채택되지 않고 새 GET의 상품이 표시된다.
  await act(async () => resolveFirstGet());
  await settle();

  assert.ok(
    getWishesCount >= 2,
    "PUT 성공 후 첫 GET을 취소하고 새 GET /api/wishes를 요청해야 함",
  );
  assert.match(main.textContent!, /캐시미어 니트/);
  assert.doesNotMatch(main.textContent!, /아직 찜한 상품이 없어요/);
  assert.equal(heartButton()!.getAttribute("aria-pressed"), "true");
});
