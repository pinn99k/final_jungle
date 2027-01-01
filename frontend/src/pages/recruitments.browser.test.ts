import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-427-5 마지막 상품이 중지된 글과 정상 글을 기업과 쇼호스트 목록에서 함께 연다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage();
  page.setDefaultTimeout(6000);
  const post = {
    companyNickname: "살구상점",
    broadcastOn: "2027-01-15",
    pay: 300000,
    description: "겨울 상품 소개",
    applyUntil: "2027-01-10T12:00:00Z",
    open: true,
    application: null,
  };
  const product = { id: 10, name: "패딩", imageUrl: "/coat.jpg", price: 5000 };
  let role = "SHOWHOST";
  let held = false;
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const request = route.request().url();
    if (!request.startsWith(url)) return route.abort();
    const path = new URL(request).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (path === "/api/auth/me") return ok({ id: 1, role, nickname: "살구" });
    const rows = [
      { ...post, id: 1, products: held ? [] : [product] },
      {
        ...post,
        id: 2,
        products: [
          { ...product, id: 20, name: "코트", imageUrl: "/other.jpg" },
        ],
      },
    ];
    if (path === "/api/recruitments")
      return ok({ recruitments: rows, nextBefore: null });
    if (
      path === "/api/recruitments/applied" ||
      path === "/api/recruitments/mine"
    )
      return ok(rows);
    return ok([]);
  });
  const first = page.locator('a[href="/recruitments/1"]');
  await page.goto(url + "recruitments");
  await first.getByText("패딩").waitFor();
  held = true;
  for (const [member, view] of [
    ["SHOWHOST", ""],
    ["SHOWHOST", "?view=applied"],
    ["COMPANY", ""],
  ]) {
    role = member;
    await page.goto(url + "recruitments" + view);
    await first.getByText("현재 공개 중인 상품이 없어요").waitFor();
    assert.equal(await first.locator("img").count(), 0);
    await page.locator('a[href="/recruitments/2"]').getByText("코트").waitFor();
  }
});
