import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createRoot } from "react-dom/client";
import { MemoryRouter } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { LiveBroadcast } from "../api/broadcasts";
import type { SearchResult } from "../api/search";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
let vite: ViteDevServer;
let FoundProducts: typeof import("./FoundProducts").FoundProducts;

before(async () => {
  class Observer {
    observe() {}
    disconnect() {}
  }
  Object.assign(globalThis, {
    window,
    document: window.document,
    ResizeObserver: Observer,
    IntersectionObserver: Observer,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
  ({ FoundProducts } = await vite.ssrLoadModule(
    "/src/search/FoundProducts.tsx",
  ));
});

after(async () => {
  await vite?.close();
  window.close();
});

const LIVE_SHOW: LiveBroadcast = {
  id: 99,
  title: "지금 방송 중인 새우젓 특가",
  hostNickname: "수아",
  startedAt: "2026-12-31T00:00:00Z",
  product: { name: "새우젓", imageUrl: "/x.jpg", price: 15000 },
  categories: ["식품"],
  kindIds: [1],
};

async function renderFound(
  t: TestContext,
  {
    sentence = "갑각류 알레르기 있어요 젓갈",
    more = [] as string[],
    onlyProducts = false,
    searchResult,
    liveBroadcasts = [LIVE_SHOW],
  }: {
    sentence?: string;
    more?: string[];
    onlyProducts?: boolean;
    searchResult: SearchResult;
    liveBroadcasts?: LiveBroadcast[];
  },
) {
  const prevFetch = globalThis.fetch;
  globalThis.fetch = (async (input: RequestInfo | URL) => {
    const url = String(input);
    const body = url.startsWith("/api/search/broadcasts")
      ? { success: true, data: [], error: null }
      : url.startsWith("/api/search")
        ? { success: true, data: searchResult, error: null }
        : url.startsWith("/api/broadcasts")
          ? { success: true, data: liveBroadcasts, error: null }
          : url.startsWith("/api/products/kinds")
            ? {
                success: true,
                data: [
                  { id: 1, category: "식품", domain: "식품", name: "젓갈" },
                ],
                error: null,
              }
            : { success: true, data: [], error: null };
    return new Response(JSON.stringify(body), {
      status: 200,
      headers: { "Content-Type": "application/json" },
    });
  }) as typeof fetch;

  const host = window.document.createElement("div");
  main.appendChild(host);
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const root = createRoot(host);
  t.after(async () => {
    await act(() => root.unmount());
    host.remove();
    client.clear();
    globalThis.fetch = prevFetch;
  });

  await act(async () => {
    root.render(
      h(
        QueryClientProvider,
        { client },
        h(
          MemoryRouter,
          { initialEntries: ["/?q=" + encodeURIComponent(sentence)] },
          h(FoundProducts, { said: { sentence, more }, onlyProducts }),
        ),
      ),
    );
  });
  // TanStack Query 비동기 응답이 화면에 그려질 때까지 기다린다.
  for (let i = 0; i < 10; i++) {
    await act(async () => {
      await new Promise((r) => setTimeout(r, 10));
    });
  }
  return host;
}

test("T-215-7 못 먹는 재료 때문에 상품과 방송이 없으면 진행 중인 방송 목록을 보이지 않는다", async (t) => {
  const dom = await renderFound(t, {
    searchResult: {
      id: "00000000-0000-0000-0000-000000000001",
      match: "NONE",
      ignored: null,
      missing: null,
      caution:
        "갑각류가 적힌 상품과 재료를 적지 않은 상품을 빼니 남은 것이 없어요.",
      live: null,
      products: [],
      next: null,
    },
  });
  const text = dom.textContent ?? "";
  assert.match(text, /갑각류가 적힌 상품과 재료를 적지 않은 상품을 빼니/);
  assert.doesNotMatch(text, /지금 방송 중인 새우젓 특가/);
  assert.ok(dom.querySelector('a[href*="/categories/"]'));
});

test("T-353-11 상품 탭에서는 비슷한 방송 묶음을 만들지 않고 비슷한 상품에 원래 순서대로 남긴다", async (t) => {
  const searchResult: SearchResult = {
    id: "00000000-0000-0000-0000-000000000002",
    match: "SIMILAR",
    ignored: null,
    missing: null,
    caution: null,
    live: null,
    products: [
      {
        id: 10,
        name: "비슷한 일반 상품 A",
        imageUrl: "/a.jpg",
        price: 10000,
        soldOut: false,
        similar: true,
        opposite: false,
        reason: "비슷해요.",
        broadcastId: null,
      },
      {
        id: 20,
        name: "비슷한 방송 중 상품 B",
        imageUrl: "/b.jpg",
        price: 20000,
        soldOut: false,
        similar: true,
        opposite: false,
        reason: "비슷해요.",
        broadcastId: 99,
      },
      {
        id: 30,
        name: "비슷한 일반 상품 C",
        imageUrl: "/c.jpg",
        price: 30000,
        soldOut: false,
        similar: true,
        opposite: false,
        reason: "비슷해요.",
        broadcastId: null,
      },
    ],
    next: null,
  };

  const dom = await renderFound(t, {
    sentence: "패딩",
    onlyProducts: true,
    searchResult,
  });
  const headings = [...dom.querySelectorAll("section > h2")].map(
    (el) => el.textContent,
  );
  assert.deepEqual(headings, ["비슷한 상품"]);
  const names = [...dom.querySelectorAll("section > ul > li")].map(
    (el) => el.textContent ?? "",
  );
  assert.equal(names.length, 3);
  assert.match(names[0], /비슷한 일반 상품 A/);
  assert.match(names[1], /비슷한 방송 중 상품 B/);
  assert.match(names[2], /비슷한 일반 상품 C/);
});

test("T-353-11 상품 탭에서 결과가 없으면 방송 목록 없이 상품 탭 안내만 보이고, 전체 탭은 전과 같다", async (t) => {
  const emptyResult: SearchResult = {
    id: "00000000-0000-0000-0000-000000000003",
    match: "NONE",
    ignored: null,
    missing: null,
    caution: null,
    live: null,
    products: [],
    next: null,
  };

  const noMore = await renderFound(t, {
    sentence: "없는물건",
    onlyProducts: true,
    searchResult: emptyResult,
  });
  assert.match(
    noMore.textContent ?? "",
    /검색 결과가 없어요\. 다른 단어로 검색해 보세요\./,
  );
  assert.doesNotMatch(noMore.textContent ?? "", /지금 방송 중인 새우젓 특가/);

  const withMore = await renderFound(t, {
    sentence: "없는물건",
    more: ["빨간색"],
    onlyProducts: true,
    searchResult: emptyResult,
  });
  assert.match(
    withMore.textContent ?? "",
    /검색 결과가 없어요\. 더한 말을 지워 보세요\./,
  );
  assert.doesNotMatch(withMore.textContent ?? "", /지금 방송 중인 새우젓 특가/);

  const allTab = await renderFound(t, {
    sentence: "없는물건",
    onlyProducts: false,
    searchResult: emptyResult,
  });
  assert.match(
    allTab.textContent ?? "",
    /검색 결과가 없어요\. 다른 단어로 검색하거나 아래 방송을 둘러보세요\./,
  );
  assert.match(allTab.textContent ?? "", /지금 방송 중인 새우젓 특가/);
});
