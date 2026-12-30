import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h, type ReactElement } from "react";
import { createRoot } from "react-dom/client";
import { MemoryRouter, useLocation } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { LiveBroadcast } from "../../api/broadcasts";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
let vite: ViteDevServer;
let DemoStage: typeof import("../DemoStage").DemoStage;
let FeaturedShows: typeof import("./FeaturedShows").FeaturedShows;

before(async () => {
  // 실제 컴포넌트와 링크를 렌더링한다. 영상 재생과 레이아웃은 브라우저에서 따로 확인한다.
  class Observer {
    observe() {}
    disconnect() {}
  }
  window.HTMLMediaElement.prototype.pause = () => {};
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
  ({ DemoStage } = await vite.ssrLoadModule("/src/broadcast/DemoStage.tsx"));
  ({ FeaturedShows } = await vite.ssrLoadModule(
    "/src/broadcast/home/FeaturedShows.tsx",
  ));
});
after(async () => {
  await vite?.close();
  window.close();
});

async function show(t: TestContext, width: number, element: ReactElement) {
  const matchMedia = (query: string) => ({
    matches: query === "(width >= 62rem)" && width >= 992,
  });
  Object.assign(globalThis, { matchMedia });
  function Screen() {
    const path = useLocation().pathname;
    return path === "/" ? element : h("output", null, path);
  }
  const root = createRoot(main);
  t.after(async () => {
    await act(() => root.unmount());
  });
  await act(async () => root.render(h(MemoryRouter, null, h(Screen))));
  return async (href: string) => {
    const link = main.querySelector<HTMLAnchorElement>(
      `.show-guide a[href="${href}"]`,
    );
    assert.ok(link);
    await act(async () => link.click());
    return main.querySelector("output")?.textContent ?? "/";
  };
}

test("T-350-4 실방송이 없으면 책상 용품을 무음으로 반복하고 휴대폰에서 다른 편을 한 번에 연다", async (t) => {
  const enter = await show(t, 390, h(DemoStage));
  const video = main.querySelector("video");
  assert.ok(video && video.src.endsWith("/desk-preview.mp4"));
  assert.ok(video.loop && video.muted);
  assert.equal(await enter("/demo/live/soap"), "/demo/live/soap");
});

for (const count of [1, 2]) {
  test(`T-350-4 실방송 ${count}개와 모의 방송은 다른 목록이며 휴대폰에서 바로 입장한다`, async (t) => {
    const channels: LiveBroadcast[] = Array.from({ length: count }, (_, i) => ({
      id: i + 1,
      title: "방송 " + i,
      hostNickname: "판매자",
      product: null,
      startedAt: "2026-12-30T00:00:00Z",
      categories: [],
      kindIds: [],
    }));
    const enter = await show(
      t,
      390,
      h(FeaturedShows, {
        mode: "live",
        channel: channels[0],
        channels,
        onPick: () => {},
        onStep: () => {},
        outdated: false,
        ended: false,
        children: null,
      }),
    );
    const live = main.querySelector('ul[aria-label="방송 목록"]');
    const demos = main.querySelectorAll('ul[aria-label="모의 방송 목록"] li');
    assert.equal(live?.children.length, count);
    assert.equal(live?.querySelectorAll('a[href^="/demo/"]').length, 0);
    assert.equal(demos.length, 4);
    for (const item of demos) assert.match(item.textContent ?? "", /모의 방송/);
    const target = count === 1 ? "/demo/live/desk" : "/broadcasts/2";
    assert.equal(await enter(target), target);
  });
}
test("T-350-4 컴퓨터에서는 다른 방송을 먼저 크게 보고 다시 누르면 입장한다", async (t) => {
  const enter = await show(t, 1440, h(DemoStage));
  const target = "/demo/live/toothpaste";
  assert.equal(await enter(target), "/");
  assert.equal(main.querySelector(".show-enter")?.getAttribute("href"), target);
  assert.equal(await enter(target), target);
});
