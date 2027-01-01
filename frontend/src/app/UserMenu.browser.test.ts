import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-474-1 상단과 내 정보 메뉴에서 현재 계정의 역할을 확인한다", async (t) => {
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage();
  const nickname = "아주긴닉네임".repeat(3);
  let role = "";
  await page.context().addCookies([{ name: "XSRF-TOKEN", value: "test", url }]);
  await page.route("**/*", (route) => {
    const request = route.request().url();
    if (!request.startsWith(url)) return route.abort();
    const path = new URL(request).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (path === "/api/auth/me")
      return ok(role ? { id: 1, role, nickname } : null);
    if (path === "/api/notifications/unread-count") return ok({ count: 105 });
    if (path === "/api/cart") return ok({ items: [] });
    return route.abort();
  });

  const header = page.locator("header.site-header");
  const opener = header.getByRole("button", { name: /^내 정보/ });
  const menu = header.locator(".account-menu");
  await page.goto(url + "terms");
  await header.getByRole("link", { name: "로그인" }).waitFor();
  assert.equal(
    await header.getByText(/^(소비자|쇼호스트|기업|운영자)$/).count(),
    0,
  );

  for (const [key, name] of Object.entries({
    BUYER: "소비자",
    SHOWHOST: "쇼호스트",
    COMPANY: "기업",
    ADMIN: "운영자",
  })) {
    role = key;
    await page.setViewportSize({ width: 1024, height: 800 });
    await page.reload();
    const badge = header.getByText(name, { exact: true });
    await badge.waitFor();
    if (key !== "ADMIN") await opener.getByText("99+").waitFor();
    await page.evaluate(() => document.fonts.ready);
    for (const width of [768, 1024, 1280, 1440]) {
      await page.setViewportSize({ width, height: 800 });
      const search = await header.locator("search").boundingBox();
      const tools = await header
        .locator(".header-tools > :first-child")
        .boundingBox();
      assert.ok(
        search && tools && search.x + search.width <= tools.x,
        `${name} ${width}px ${search && tools && tools.x - search.x - search.width}`,
      );
      if (key === "COMPANY") {
        const links = header.locator(".header-tools > .header-link");
        assert.equal(await links.count(), 3);
        assert.equal(
          await header
            .getByRole("link", { name: "주문함", exact: true })
            .getAttribute("href"),
          "/seller/orders",
        );
        assert.ok(
          await links.evaluateAll((items) =>
            items.every((item) => item.scrollWidth <= item.clientWidth),
          ),
          `기업 메뉴 글자와 아이콘 ${width}px`,
        );
      }
    }
    await opener.click();
    const inside = menu.getByText(name, { exact: true });
    await inside.waitFor();
    await page.keyboard.press("Escape");
    await menu.waitFor({ state: "hidden" });

    await page.setViewportSize({ width: 360, height: 800 });
    assert.equal(await badge.isVisible(), false);
    await opener.click();
    await inside.waitFor();
    const label = await inside.boundingBox();
    assert.ok(label && label.x + label.width <= 360);
    assert.ok(await menu.getByText(nickname).isVisible());
  }
  await page.evaluate(() => {
    window.dispatchEvent(
      new StorageEvent("storage", { key: "tcomuse-auth-changed" }),
    );
  });
  await header
    .getByText("운영자", { exact: true })
    .waitFor({ state: "detached" });
});
