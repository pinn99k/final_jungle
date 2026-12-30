import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import type { LiveBroadcast } from "../../api/broadcasts";

test("T-350-4 폭 390px에서 실방송 아래 모의 방송 네 편의 표시가 각각 보인다", async (t) => {
  const browser = await chromium
    .launch({ channel: "chrome" })
    .catch((error) => {
      // CI에서는 Chrome이 없거나 시작하지 못해도 검사를 실패시킨다.
      if (process.env.CI || !/not found|doesn't exist/i.test(error.message))
        throw error;
      t.skip("Chrome이 설치된 환경에서 실행하세요.");
    });
  if (!browser) return;
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage({
    viewport: { width: 390, height: 844 },
    isMobile: true,
    hasTouch: true,
  });
  page.setDefaultTimeout(10000);
  const broadcasts: LiveBroadcast[] = [];
  const responses: Record<string, unknown> = {
    "/api/auth/me": null,
    "/api/products": { products: [], nextBefore: null },
    "/api/products/kinds": [],
    "/api/broadcasts": broadcasts,
    "/api/broadcasts/1": { playbackUrl: null },
  };
  await page.route("**/*", (route) => {
    const request = route.request().url();
    if (!request.startsWith(url)) return route.abort();
    const { pathname } = new URL(request);
    if (!pathname.startsWith("/api/")) return route.continue();
    if (!(pathname in responses)) return route.abort();
    return route.fulfill({
      json: { success: true, data: responses[pathname], error: null },
    });
  });

  for (const id of [1, 2]) {
    broadcasts.push({
      id,
      title: "방송 " + id,
      hostNickname: "판매자",
      product: null,
      startedAt: "2026-12-30T00:00:00Z",
      categories: [],
      kindIds: [],
    });
    await page.goto(url);
    const list = page.getByRole("list", {
      name: "모의 방송 목록",
      exact: true,
    });
    await list.waitFor();
    await page.evaluate(() => document.fonts.ready);
    assert.equal(await page.evaluate(() => innerWidth), 390);
    const live = page.getByRole("list", { name: "방송 목록", exact: true });
    assert.equal(await live.getByRole("listitem").count(), id);
    const cards = await list.getByRole("listitem").all();
    assert.equal(cards.length, 4);
    for (const [index, card] of cards.entries()) {
      await card.scrollIntoViewIfNeeded();
      const label = card.getByText("모의 방송", { exact: true });
      // 가로 목록을 넘긴 뒤 글자가 숨거나 다른 요소에 가려졌는지도 확인한다.
      const visible = await label.evaluate((el) => {
        if (
          !el.checkVisibility({
            opacityProperty: true,
            visibilityProperty: true,
          })
        )
          return false;
        const { left, top, width, height } = el.getBoundingClientRect();
        return (
          width > 0 &&
          height > 0 &&
          document.elementFromPoint(left + width / 2, top + height / 2) === el
        );
      });
      assert.ok(
        visible,
        `실방송 ${id}개, 모의 방송 ${index + 1}번째 표시가 가려짐`,
      );
    }
  }
});
