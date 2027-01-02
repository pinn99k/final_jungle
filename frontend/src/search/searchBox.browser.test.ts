import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-452-1 검색을 확정한 문장만 같은 탭에서 다시 쓰고 삭제한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());

  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
  });
  const page = await context.newPage();
  page.setDefaultTimeout(7000);
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.name));
  let member = 3;
  await page
    .context()
    .addCookies([{ name: "XSRF-TOKEN", value: "test-session", url }]);
  await context.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.context().route("**/*", (route) => {
    const req = route.request();
    if (!req.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(req.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    const answers: Record<string, unknown> = {
      "/api/cart": { items: [] },
      "/api/auth/me": { id: member, nickname: "봄", role: "BUYER" },
      "/api/notifications/unread-count": { count: 0 },
      "/api/search": {
        id: null,
        match: "NONE",
        ignored: null,
        missing: null,
        live: null,
        products: [],
        next: null,
      },
    };
    return route.fulfill({
      json: { success: true, data: answers[pathname] ?? [], error: null },
    });
  });
  await page.goto(url + "?q=봄");
  const input = page.getByRole("searchbox");
  const recent = page.getByRole("list", { name: "최근 검색어" });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  await input.fill("니");
  await input.dispatchEvent("compositionstart");
  await input.press("Enter");
  assert.equal(new URL(page.url()).searchParams.get("q"), "봄");
  await input.dispatchEvent("compositionend");
  for (const value of ["니트", "가디건", "니트"]) {
    await input.fill(value);
    await input.press("Enter");
    await page.waitForURL((u) => u.searchParams.get("q") === value);
  }
  // 같은 탭에서 직전 검색어로 곧바로 돌아가도 마지막으로 제출한 값이 남는다.
  await page.getByRole("heading", { name: "니트 검색 결과" }).waitFor();
  await page.evaluate(() => {
    for (const value of ["가디건", "니트"]) {
      const box = document.querySelector<HTMLInputElement>(
        'input[type="search"]',
      )!;
      box.value = value;
      box.form!.requestSubmit();
    }
  });
  assert.equal(new URL(page.url()).searchParams.get("q"), "니트");
  await page.getByRole("heading", { name: "니트 검색 결과" }).waitFor();
  assert.equal(await input.inputValue(), "니트");
  await input.focus();
  assert.deepEqual(await recent.locator("li").allInnerTexts(), [
    "니트",
    "가디건",
  ]);
  await button("검색어 지우기").click();
  assert.equal(await input.inputValue(), "");
  assert.ok(await recent.isVisible());
  await button("니트").click();
  assert.equal(await input.inputValue(), "니트");
  await input.focus();
  await button("니트 검색 기록 삭제").click();
  assert.deepEqual(await recent.locator("li").allInnerTexts(), ["가디건"]);
  await page.reload();
  await input.focus();
  await button("가디건").waitFor();
  const other = await page.context().newPage();
  await other.goto(url + "?q=봄");
  await other.getByRole("searchbox").focus();
  assert.equal(
    await other.getByRole("list", { name: "최근 검색어" }).count(),
    0,
  );
  await other.close();
  member = 9;
  await page.reload();
  await input.focus();
  await page.getByText("이렇게 찾아보세요").waitFor();
  assert.equal(await recent.count(), 0);
  await t.test(
    "T-454-1 첫 화면에서만 로딩 자리를 두고 인터넷이 돌아오면 잠깐 알린다",
    async () => {
      let release!: () => void;
      const pending = new Promise<void>((done) => {
        release = done;
      });
      await page.route("**/api/search?*", async (route) => {
        await pending;
        await route.fallback();
      });
      await input.fill("패딩");
      await input.press("Enter");
      const loading = page
        .getByRole("status")
        .filter({ hasText: "상품을 찾는 중" });
      try {
        await loading.waitFor({ state: "attached" });
        assert.ok(await loading.locator(".product-art").count());
      } finally {
        release();
      }
      await page.getByText(/검색 결과가 없어요/).waitFor();
      assert.equal(await loading.count(), 0);
      const restored = page.getByText("인터넷에 다시 연결됐어요.");
      await page.evaluate(() => window.dispatchEvent(new Event("online")));
      assert.equal(await restored.count(), 0);
      await input.focus();
      await page.evaluate(() => {
        window.dispatchEvent(new Event("offline"));
        window.dispatchEvent(new Event("online"));
      });
      await restored.waitFor();
      assert.ok(await input.evaluate((el) => el === document.activeElement));
      await restored.waitFor({ state: "hidden" });
    },
  );
  assert.deepEqual(errors, []);
});
