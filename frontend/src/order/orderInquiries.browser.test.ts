import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-362-5 내 주문에서 판매자를 골라 묻고 기업 문의함에서 답한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const now = new Date().toISOString();
  const item = (id: number, company: number, name: string) => ({
    id,
    productId: id,
    name,
    unitPrice: 1000,
    quantity: 1,
    optionName: null,
    imageUrl: "/item.jpg",
    canceledQuantity: 0,
    broadcast: null,
    shipping: null,
    inquirySeller: {
      id: company,
      name: company === 4 ? "살구상점" : "다른상점",
    },
  });
  const order = {
    id: 17,
    orderedAt: now,
    canceledAt: null,
    totalAmount: 3000,
    canceledAmount: 0,
    refundingAmount: 0,
    items: [item(1, 4, "면 양말"), item(2, 4, "양말 세트"), item(3, 5, "비누")],
  };
  const messages: {
    id: number;
    inquiryId: number;
    body: string;
    createdAt: string;
    author: string;
  }[] = [];
  const posts: unknown[] = [];
  const status = () =>
    messages.length === 0
      ? "NEW"
      : messages.at(-1)?.author === "BUYER"
        ? "WAITING"
        : "ANSWERED";
  let conflict = true;
  async function visit(role: "BUYER" | "COMPANY", guest = false) {
    const buyer = role === "BUYER";
    const page = await browser.newPage({
      viewport: { width: 360, height: 800 },
    });
    await page
      .context()
      .addCookies([{ url, name: "XSRF-TOKEN", value: "session" }]);
    await page.route("**/*", async (route) => {
      const req = route.request();
      const address = req.url();
      if (!address.startsWith(url)) return route.abort();
      const path = new URL(address).pathname;
      if (!path.startsWith("/api/")) return route.continue();
      const ok = (data: unknown) =>
        route.fulfill({ json: { success: true, data, error: null } });
      if (path === "/api/auth/me")
        return ok({
          id: buyer ? 3 : 4,
          nickname: "살구",
          role,
          expiresAt: guest ? now : null,
        });
      if (path === "/api/orders")
        return ok({ orders: [order], nextBefore: null });
      if (path === "/api/seller/orders")
        return ok({ orders: [], nextBefore: null });
      if (path === "/api/seller/order-inquiries")
        return ok({
          entries: [
            {
              orderId: 17,
              productName: "면 양말",
              status: status(),
              updatedAt: now,
            },
          ],
          nextBefore: null,
        });
      if (path === "/api/orders/17/inquiries/4") {
        if (req.method() === "GET") return ok({ status: status(), messages });
        const body = req.postDataJSON();
        posts.push(body);
        if (conflict) {
          conflict = false;
          return route.fulfill({
            status: 409,
            json: {
              success: false,
              error: { code: "INVALID_STATE", message: "다시 확인해 주세요." },
            },
          });
        }
        messages.push({
          id: messages.length + 1,
          author: role,
          inquiryId: 1,
          body: body.body,
          createdAt: now,
        });
        return ok(null);
      }
      return ok(null);
    });
    await page.goto(url + (buyer ? "orders" : "seller/orders"));
    page.setDefaultTimeout(10000);
    return page;
  }
  const buyer = await visit("BUYER");
  const ask = buyer.getByRole("button", { name: /살구상점.*판매자 문의/ });
  await ask.click();
  assert.equal(
    await buyer.getByRole("button", { name: /판매자 문의/ }).count(),
    2,
  );
  const draft = buyer.getByLabel("문의 내용");
  await draft.fill("발송일을 알려 주세요.");
  const send = buyer.getByRole("button", { name: "문의 보내기" });
  await send.click();
  await buyer.getByText(/문의 상태가 바뀌었어요/).waitFor();
  assert.equal(await draft.inputValue(), "발송일을 알려 주세요.");
  await buyer.getByRole("button", { name: "대화 새로 고침" }).click();
  await send.click();
  await buyer.getByText("답변 대기", { exact: true }).waitFor();
  const seller = await visit("COMPANY");
  await seller.getByRole("button", { name: "문의", exact: true }).click();
  await seller.getByRole("button", { name: /면 양말/ }).click();
  await seller.getByText("발송일을 알려 주세요.", { exact: true }).waitFor();
  await seller.getByLabel("답변 내용").fill("내일 발송해요.");
  await seller.getByRole("button", { name: "답변 보내기" }).click();
  await seller.getByText("내일 발송해요.", { exact: true }).waitFor();
  await buyer.getByRole("button", { name: "대화 새로 고침" }).click();
  await buyer.getByText("내일 발송해요.", { exact: true }).waitFor();
  assert.deepEqual(posts, [
    { body: "발송일을 알려 주세요.", lastMessageId: 0, startNew: true },
    { body: "발송일을 알려 주세요.", lastMessageId: 0, startNew: true },
    { body: "내일 발송해요.", lastMessageId: 1, startNew: false },
  ]);
  for (const page of [buyer, seller]) {
    assert.equal(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
      true,
    );
    await page.evaluate(() =>
      window.dispatchEvent(
        new StorageEvent("storage", { key: "tcomuse-auth-changed" }),
      ),
    );
    await page.getByText("로그인한 계정이 바뀌었어요.").waitFor();
    assert.equal(await page.getByText("내일 발송해요.").count(), 0);
  }
  const guest = await visit("BUYER", true);
  await guest.locator('article a[href="/products/1"]').waitFor();
  assert.equal(
    await guest.getByRole("button", { name: /판매자 문의/ }).count(),
    0,
  );
});
