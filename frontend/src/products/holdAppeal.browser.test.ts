import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-476-5 판매 중지 소명을 제출하고 운영자가 재개 또는 중지 유지를 결정한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const photo = "public/demo/desk-keyboard.jpg";
  const createdAt = new Date().toISOString();
  const name = "린넨 반팔 셔츠";
  const reason = "사진이 상품과 달라요.";
  const explanation = "같은 셔츠의 뒷면입니다." + "소명".repeat(90);
  for (const width of [390, 1440]) {
    const lift = width === 390;
    const result = lift
      ? "앞뒤 사진을 확인했어요."
      : "다른 상품이 포함되어 있어요.";
    const photoCount = lift ? 3 : 0;
    const page = await browser.newPage({ viewport: { width, height: 844 } });
    page.setDefaultTimeout(9000);
    await page
      .context()
      .addCookies([{ name: "XSRF-TOKEN", value: "appeal-test", url }]);
    const seller = { id: 1, role: "COMPANY", nickname: "판매자" };
    let member = seller;
    let status: string | null = null;
    let sent: unknown;
    let form = "";
    const history = "/api/admin/product-submissions";
    const product = "/api/admin/products/15";
    await page.routeWebSocket("**/ws", (s) => s.onMessage(() => {}));
    await page.route("**/*", (route) => {
      const req = route.request();
      if (!req.url().startsWith(url)) return route.abort();
      const path = new URL(req.url()).pathname;
      if (!path.startsWith("/api/")) return route.continue();
      if (
        path === product + "/images/0" ||
        path.startsWith("/api/admin/product-holds/7/images/")
      )
        return route.fulfill({ path: photo, contentType: "image/jpeg" });
      if (path === "/api/products/mine/holds/7/appeal") {
        form = req.postDataBuffer()!.toString();
        status = "PENDING";
        return route.fulfill({
          status: 202,
          json: { success: true, data: null, error: null },
        });
      }
      if (path === product + "/actions" && req.method() === "POST") {
        sent = req.postDataJSON();
        status = lift ? "RESTORED" : "KEPT";
        return route.fulfill({
          json: { success: true, data: null, error: null },
        });
      }
      const lastAction = {
        id: 7,
        decision: "HOLD",
        reason,
        createdAt,
        reviewer: "검수자",
        appeal: status
          ? {
              status,
              explanation,
              photoCount: status === "PENDING" ? photoCount : 0,
              createdAt,
              reason: sent ? result : null,
              reviewer: sent ? "운영자" : null,
              decidedAt: sent ? createdAt : null,
            }
          : null,
      };
      const items =
        status === "RESTORED"
          ? []
          : [
              {
                id: null,
                productId: 15,
                name,
                seller: seller.nickname,
                verdict: null,
                reviewer: null,
                reason: null,
                createdAt,
                decidedAt: null,
                lastAction,
              },
            ];
      const data: Record<string, unknown> = {
        "/api/auth/me": member,
        "/api/broadcasts": [],
        "/api/products/mine": [],
        "/api/products/mine/submissions": {
          submissions: [
            {
              submissionId: null,
              productId: 15,
              holdActionId: 7,
              name,
              reason,
              createdAt,
              status: status === "RESTORED" ? "APPROVED" : "HELD",
              holdAppealStatus: status,
              holdAppealReason: sent ? result : null,
            },
          ],
          nextBefore: null,
        },
        [history]: {
          items: [],
          pagination: { page: 1, pageSize: 50, totalCount: 0 },
        },
        [history + "/history"]: {
          items,
          pagination: { page: 1, pageSize: 20, totalCount: items.length },
        },
        [product]: {
          price: 35000,
          kind: null,
          description: null,
          tags: [],
          options: [{ stock: 3, color: null, size: null }],
          facts: { origin: null, features: [], notices: [] },
          photoCount: 1,
        },
        [product + "/actions"]: { items: [lastAction], nextBefore: null },
      };
      if (!(path in data)) return route.abort();
      return route.fulfill({
        json: { success: true, data: data[path], error: null },
      });
    });
    const button = (name: string) =>
      page.getByRole("button", { name, exact: true });
    const fits = async () =>
      assert.ok(
        await page.evaluate(
          () =>
            document.documentElement.scrollWidth <=
            document.documentElement.clientWidth,
        ),
      );
    await page.goto(url + "products");
    await page.getByText("중지 사유 · 미분류").waitFor();
    await button("이의제기").click();
    const submit = button("이의제기 제출하기");
    assert.ok(await submit.isDisabled());
    await page
      .getByRole("textbox", { name: /판매 중지 이의제기 사유/ })
      .fill(explanation);
    if (photoCount) {
      await page
        .locator("input[type=file]")
        .setInputFiles([photo, photo, photo]);
      await page.getByAltText("고른 사진 3").waitFor();
    }
    await fits();
    await submit.click();
    await page.getByText("이의제기 접수 · 재심사 중").waitFor();
    assert.ok(form.includes(JSON.stringify({ explanation })));
    assert.equal(form.match(/name="images"/g)?.length ?? 0, photoCount);
    assert.equal(await button("이의제기").count(), 0);
    member = { id: 2, role: "ADMIN", nickname: "운영자" };
    await page.goto(url + "admin?view=products");
    await button("판매 중지").click();
    await button("이의제기 검토").click();
    await page.getByText(explanation, { exact: true }).first().waitFor();
    const action = lift ? "재승인" : "중지 유지";
    await button(action + " 사유 작성").click();
    assert.equal(await page.getByAltText(/^증빙 사진 /).count(), photoCount);
    await fits();
    const confirm = button(lift ? "재승인하고 공개" : "중지 유지 확정");
    assert.ok(await confirm.isDisabled());
    await page.getByRole("textbox", { name: action + " 사유" }).fill(result);
    await confirm.click();
    await page
      .getByText(
        lift
          ? "재승인해 상품을 다시 공개했어요."
          : "판매 중지를 유지하고 사유를 전달했어요.",
      )
      .waitFor();
    assert.deepEqual(sent, {
      decision: lift ? "LIFT" : "KEEP",
      lastActionId: 7,
      reason: result,
    });
    member = seller;
    await page.goto(url + "products");
    await page.getByText(result, { exact: true }).waitFor();
    await page
      .getByText(
        lift ? "재심사 결과 · 판매 재개" : "재심사 결과 · 판매 중지 유지",
      )
      .waitFor();
    assert.equal(await button("이의제기").count(), 0);
    await fits();
    await page.close();
  }
});
