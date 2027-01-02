import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

const PRODUCTS = [
  { id: 1, name: "울 니트", imageUrl: "/a.jpg", price: 39_900, stock: 1_200 },
  { id: 2, name: "기모 바지", imageUrl: "/b.jpg", price: 29_900, stock: 0 },
];
const KNIT = {
  id: 1,
  name: "울 니트",
  price: 39_900,
  priceLocked: true,
  options: [{ id: 11, color: null, size: null, stock: 1_200 }],
};

test("T-315-21 상품을 고를 때 재고가 보이고, 가격이 잠겨도 재고는 바꿀 수 있다고 알린다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  page.setDefaultTimeout(8_000);
  await page.context().addCookies([{ name: "XSRF-TOKEN", value: "a1", url }]);
  const answers: Record<string, unknown> = {
    "/api/auth/me": { id: 3, role: "COMPANY", nickname: "포근상점" },
    "/api/ai-broadcasts/availability": {
      open: true,
      leadMinutes: 1_440,
      testing: false,
    },
    "/api/products/mine": PRODUCTS,
    "/api/products/mine/1": KNIT,
    "/api/products/mine/submissions": { submissions: [], nextBefore: null },
  };
  await page.routeWebSocket("**/ws", () => {});
  await page.route(url + "api/**", (route) => {
    const { pathname } = new URL(route.request().url());
    return pathname in answers
      ? route.fulfill({
          json: { success: true, data: answers[pathname], error: null },
        })
      : route.abort();
  });

  await page.goto(url + "studio/ai/new");
  const row = (name: string) =>
    page.getByRole("listitem").filter({ hasText: name });
  await row("울 니트").getByText("재고 1,200개").waitFor();
  await row("기모 바지").getByText("품절").waitFor();
  const wide = await page.evaluate(() => document.body.scrollWidth);
  assert.ok(wide <= 390, `옆으로 밀린다: ${wide}`);

  await page.goto(url + "products");
  await page.getByRole("button", { name: /^울 니트 가격/ }).click();
  await page.getByText(/재고는 지금도 바꿀 수 있어요/).waitFor();
  assert.ok(await page.getByLabel("가격 (원)").isDisabled());
  assert.ok(await page.getByLabel("재고 (개)").isEnabled());
});
