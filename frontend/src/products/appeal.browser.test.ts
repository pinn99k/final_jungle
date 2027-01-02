import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-470-4 판매자가 반려 사유를 확인하고 재심사를 요청하면 운영자가 소명과 자료를 검토한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const photo = "public/demo/desk-keyboard.jpg";
  const original = {
    submissionId: 17,
    name: "무선 키보드",
    reason: "구성품이 보이지 않아요.",
    status: "REJECTED",
    createdAt: new Date().toISOString(),
  };
  const explanation = "수신기는 키보드 뒷면에 있습니다." + "확인".repeat(100);
  const reason = "키보드와 수신기를 확인했습니다.";
  for (const width of [390, 1440]) {
    const approve = width === 390;
    const page = await browser.newPage({ viewport: { width, height: 844 } });
    page.setDefaultTimeout(9000);
    await page
      .context()
      .addCookies([{ name: "XSRF-TOKEN", value: "appeal-test", url }]);
    const seller = { id: 1, role: "COMPANY", nickname: "판매자" };
    let member = seller;
    let submitted = false;
    let decision = "";
    const pending = {
      submissionId: 21,
      name: original.name,
      originalId: 17,
      originalReason: original.reason,
      createdAt: original.createdAt,
      status: "PENDING",
      reason: null,
    };
    await page.routeWebSocket("**/ws", (s) => s.onMessage(() => {}));
    await page.route("**/*", (route) => {
      const req = route.request();
      if (!req.url().startsWith(url)) return route.abort();
      const path = new URL(req.url()).pathname;
      if (!path.startsWith("/api/")) return route.continue();
      if (path === "/api/admin/product-submissions/21/images/0")
        return route.fulfill({ path: photo, contentType: "image/jpeg" });
      if (path === "/api/products" && req.method() === "POST") {
        const body = req.postDataBuffer()!.toString();
        assert.ok(
          body.includes('"originalId":17') && body.includes(explanation),
        );
        assert.equal(submitted, false);
        submitted = true;
      }
      if (path === "/api/admin/product-submissions/21") {
        assert.equal(req.method(), "POST");
        assert.deepEqual(req.postDataJSON(), {
          decision: approve ? "APPROVE" : "REJECT",
          reason,
        });
        decision = approve ? "APPROVED" : "REJECTED";
      }
      const receipt = decision
        ? {
            ...pending,
            status: decision,
            approvalReason: approve ? reason : null,
            reason: approve ? null : reason,
          }
        : pending;
      const data: Record<string, unknown> = {
        "/api/auth/me": member,
        "/api/broadcasts": [],
        "/api/products/mine": [],
        "/api/products/mine/submissions": {
          submissions: [submitted ? receipt : original],
          nextBefore: null,
        },
        "/api/products/choices": { kinds: [], colors: [] },
        "/api/products/popular-tags": [],
        "/api/products/form": {
          name: "기타",
          automaticApproval: false,
          color: { label: "색상", required: false },
          sizes: null,
          features: [],
          notices: [],
        },
        "/api/products": pending,
        "/api/admin/product-submissions": decision
          ? []
          : [
              {
                id: 21,
                name: original.name,
                price: 35000,
                seller: seller.nickname,
                description: null,
                tags: [],
                kind: null,
                options: [{ stock: 3, color: null, size: null }],
                facts: { origin: null, features: [], notices: [] },
                photoCount: 1,
                verdict: "UNCERTAIN",
                createdAt: original.createdAt,
                appeal: {
                  originalId: 17,
                  originalName: original.name,
                  originalReason: original.reason,
                  explanation,
                },
              },
            ],
        "/api/admin/product-submissions/21": null,
      };
      if (
        path === "/api/admin/product-submissions" &&
        new URL(req.url()).searchParams.has("page")
      ) {
        const items = data[path] as unknown[];
        data[path] = {
          items,
          pagination: { page: 1, pageSize: 50, totalCount: items.length },
        };
      }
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
    const link = page.getByRole("link", { name: "이의제기", exact: true });
    await link.click();
    await page.getByText(/반려 사유 · 구성품/).waitFor();
    await page.locator("textarea[name=explanation]").fill(explanation);
    await page.getByLabel("분야").selectOption("none");
    await page.locator("input[type=file]").setInputFiles(photo);
    await page.getByAltText("대표 사진 미리보기").waitFor();
    assert.equal(
      await page.locator("input[name=name]").inputValue(),
      original.name,
    );
    await page.locator("input[name=price]").fill("35000");
    await page.getByLabel("재고 (개)").fill("3");
    await fits();
    await button("이의제기 내용 확인").click();
    for (const name of [
      "사진과 이름이 맞아요",
      /원이 맞아요/,
      "이의제기 제출하기",
    ]) {
      const next = page.getByRole("dialog").getByRole("button", { name });
      await next.waitFor();
      await page.waitForTimeout(550);
      await next.click();
    }
    await page.getByText("재심사 중", { exact: true }).waitFor();
    assert.equal(await link.count(), 0);
    member = { id: 2, role: "ADMIN", nickname: "운영자" };
    await page.goto(url + "admin?view=products");
    await page.getByRole("button", { name: /재심사.*검수하기/ }).click();
    await page.getByText(explanation, { exact: false }).waitFor();
    await page.getByText(original.reason, { exact: false }).waitFor();
    await fits();
    await button(approve ? "승인" : "반려 사유 작성").click();
    const confirm = button(approve ? "승인하고 공개" : "반려하기");
    assert.equal(await confirm.isDisabled(), true);
    await page.locator("textarea:visible").fill(reason);
    await confirm.click();
    await page
      .getByText(
        approve
          ? /승인한 상품을 공개했어요/
          : /반려 사유를 판매자에게 전달했어요/,
      )
      .waitFor();
    member = seller;
    await page.goto(url + "products");
    await page.getByText(reason, { exact: false }).waitFor();
    assert.equal(await link.count(), 0);
    await fits();
    await page.close();
  }
});
