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

  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const root = createRoot(main);
  t.after(async () => {
    await act(() => root.unmount());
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
  return main;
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
