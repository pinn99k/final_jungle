import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import type { BroadcastReport } from "../api/broadcasts.ts";

function product(name: string, salesAmount: number) {
  return {
    name,
    salesAmount,
    orderCount: salesAmount ? 1 : 0,
    buyerCount: salesAmount ? 1 : 0,
    introducedMs: null,
    newVisitorCount: null,
    clickerCount: null,
    sceneViewerCount: null,
  };
}

test("T-321-1, T-321-2 종료 브리핑은 전체 주문과 상품별 실적을 구분하고 없는 기록을 추정하지 않는다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({
    viewport: { width: 1440, height: 900 },
  });
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  const path = "/api/broadcasts/321";
  const broadcast = {
    id: 321,
    title: "새해맞이 겨울 아우터 기획전",
    status: "ENDED",
    endReason: "HOST",
    aiHosted: false,
    startedAt: "2027-01-02T03:00:00Z",
    products: [],
  };
  const report: BroadcastReport = {
    visitorCount: 12,
    peak: { offsetMs: 10000, count: 8 },
    trend: [{ offsetMs: 10000, count: 8 }],
    averageWatchMs: 28000,
    durationMs: 120000,
    chatCount: 37,
    productClicks: null,
    sceneViews: null,
    endReason: "HOST",
    orderCount: 1,
    salesAmount: 169000,
    products: [product("니트", 49000), product("울 코트", 120000)],
    timeline: [
      {
        type: "PURCHASED",
        offsetMs: 20000,
        productName: "니트, 울 코트",
        amount: 169000,
      },
    ],
  };
  const replies: Record<string, unknown> = {
    "/api/auth/me": { id: 1, nickname: "겨울옷", role: "COMPANY" },
    [path]: broadcast,
    [path + "/report"]: report,
    [path + "/review"]: { canReview: false, review: null },
  };
  await page.routeWebSocket("**/ws", () => {});
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(request.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    if (!(pathname in replies)) return route.abort();
    return route.fulfill({
      json: { success: true, data: replies[pathname], error: null },
    });
  });

  const briefing = page.getByRole("region", { name: "방송 종료 브리핑" });
  const table = page.getByRole("table", { name: "상품별 성과" });
  const read = async () => {
    await page.goto(url + "broadcasts/321/report", {
      waitUntil: "domcontentloaded",
    });
    await briefing.waitFor();
    await page.getByText(broadcast.title, { exact: true }).waitFor();
    await page.evaluate(() => document.fonts.ready);
    assert.ok(
      await briefing.evaluate((section) => {
        const { top, bottom } = section.getBoundingClientRect();
        return top >= 0 && bottom <= innerHeight;
      }),
      "방송 종료 브리핑이 첫 화면 안에 보여야 한다",
    );
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
  };
  const value = (label: string) =>
    briefing
      .getByText(label, { exact: true })
      .locator("..")
      .locator("dd")
      .first()
      .textContent();
  await read();
  assert.equal(await value("총 구매 건수"), "1건");
  assert.equal(await value("총 판매 금액"), "169,000원");
  const coat = table.getByRole("row", { name: /울 코트/ });
  const amount = await coat.getByRole("cell").last().innerText();
  assert.ok(amount.includes("120,000원"));
  const topSeller = await value("판매액 1위");
  assert.ok(topSeller?.includes("울 코트") && topSeller.includes("120,000원"));
  assert.deepEqual(await table.getByRole("rowheader").allTextContents(), [
    "니트",
    "울 코트",
  ]);
  for (const label of ["많이 묻는 질문", "미답변 질문", "반응이 좋았던 말"]) {
    assert.equal(await value(label), "기록 없음");
  }

  await page.setViewportSize({ width: 390, height: 844 });
  broadcast.aiHosted = true;
  const longName = "한겨울에도 따뜻한 프리미엄 울 캐시미어 벨티드 롱 코트";
  report.products = [
    product("니트", 49000),
    product(longName, 1000000),
    product("패딩", 1000000),
  ];
  report.salesAmount = 2049000;
  report.timeline = [
    {
      type: "PURCHASED",
      offsetMs: 20000,
      productName: "니트, 코트, 패딩",
      amount: 2049000,
    },
  ];
  await read();
  const joint = await value("판매액 공동 1위 · 2개 상품");
  assert.ok(joint && joint.includes(longName));
  assert.ok(joint.includes("각 1,000,000원"));
  assert.equal(await value("총 판매 금액"), "2,049,000원");

  report.orderCount = 0;
  report.salesAmount = 0;
  report.timeline = [];
  report.products = [product("니트", 0), product("패딩", 0)];
  await read();
  assert.equal(await value("총 구매 건수"), "0건");
  assert.equal(await value("총 판매 금액"), "0원");
  assert.equal(await value("판매 상품"), "판매된 상품 없음");
  assert.equal(await briefing.getByText(/1위/).count(), 0);
  report.products = [];
  await read();
  assert.equal(await value("판매 상품"), "상품 기록 없음");
  assert.deepEqual(errors, []);
});
