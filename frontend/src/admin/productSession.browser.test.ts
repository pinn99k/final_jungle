import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-403-6 T-403-7 다른 탭의 로그아웃과 계정 전환은 열린 검수 자료와 결정을 닫는다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const context = await browser.newContext();
  await context.addCookies([
    { name: "XSRF-TOKEN", value: "test-session", url },
  ]);
  const page = await context.newPage();
  page.setDefaultTimeout(6000);
  const other = await context.newPage();
  await other.goto(url + "demo/coat.svg");
  const admin = { id: 1, role: "ADMIN", nickname: "운영자" };
  let member: typeof admin | null = admin;
  const decisions: string[] = [];
  const createdAt = new Date().toISOString();
  const product = {
    id: 8,
    name: "검수 상품",
    seller: "판매자",
    price: 10000,
    description: "비공개 설명",
    kind: null,
    tags: [],
    options: [{ stock: 1, color: null, size: null }],
    facts: { origin: null, features: [], notices: [] },
    photoCount: 1,
    verdict: "UNCERTAIN",
    createdAt,
  };
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const path = new URL(request.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/admin/product-submissions/8/images/0")
      return route.fulfill({
        path: "public/demo/coat.svg",
        contentType: "image/svg+xml",
      });
    const before = new URL(request.url()).searchParams.get("before");
    const data: Record<string, unknown> = {
      "/api/auth/me": member,
      "/api/broadcasts": [],
      "/api/products/mine": [],
      "/api/products/mine/submissions":
        before === "2"
          ? {
              submissions: [
                {
                  submissionId: 1,
                  name: "반려 상품",
                  status: "REJECTED",
                  reason: "비공개 사유",
                  createdAt,
                },
              ],
              nextBefore: null,
            }
          : {
              submissions: Array.from({ length: 20 }, (_, i) => ({
                submissionId: 21 - i,
                name: "신청 상품 " + (21 - i),
                status: "PENDING",
                reason: null,
                createdAt,
              })),
              nextBefore: 2,
            },
      "/api/admin/product-submissions": {
        items: [product],
        pagination: { page: 1, pageSize: 50, totalCount: 1 },
      },
      "/api/admin/product-submissions/8": null,
    };
    if (
      path === "/api/admin/product-submissions/8" &&
      request.method() === "POST"
    )
      decisions.push(request.postDataJSON().decision);
    if (!(path in data)) return route.abort();
    return route.fulfill({
      json: { success: true, data: data[path], error: null },
    });
  });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const confirm = button("승인하고 공개");
  const open = async (action: "approve" | "reject" = "approve") => {
    member = admin;
    await page.goto(url + "admin?view=products");
    await page.getByRole("button", { name: /검수하기/ }).click();
    if (action === "approve") {
      await button("승인").click();
      await confirm.waitFor();
    } else {
      await button("반려 사유 작성").click();
      await page.getByRole("textbox", { name: /반려 사유/ }).fill("검수 의견");
    }
  };
  const hidden = async () => {
    await page
      .getByText("로그인 정보가 바뀌었어요. 새로고침해 주세요.")
      .waitFor();
    assert.equal(await page.getByAltText("검수 상품 사진 1").count(), 0);
    assert.equal(await page.getByText("비공개 설명").count(), 0);
    assert.equal(await confirm.count(), 0);
    assert.equal(await button("반려하기").count(), 0);
  };
  await open();
  member = null;
  await other.evaluate(() =>
    localStorage.setItem("tcomuse-auth-changed", "logout"),
  );
  await hidden();

  // 탭 간 알림이 도착하지 않아도 마지막으로 본 계정으로만 결정한다.
  await open();
  member = { ...admin, id: 2 };
  await confirm.click();
  await hidden();
  await open("reject");
  member = { ...admin, id: 2 };
  await button("반려하기").click();
  await hidden();
  assert.deepEqual(decisions, []);

  await open();
  await confirm.click();
  await page.getByText("승인한 상품을 공개했어요.").waitFor();
  assert.deepEqual(decisions, ["APPROVE"]);

  member = { id: 3, role: "COMPANY", nickname: "판매자" };
  await page.goto(url + "products");
  const more = button("검수 내역 더 보기");
  await more.waitFor();
  const rows = page
    .getByRole("region", { name: "검수 결과" })
    .getByRole("listitem");
  assert.equal(await rows.count(), 20);
  await more.click();
  await page.getByText("비공개 사유").waitFor();
  assert.equal(await rows.count(), 21);
  assert.equal(await more.count(), 0);
  member = { ...member, id: 4 };
  await other.evaluate(() => {
    const channel = new BroadcastChannel("tcomuse-auth");
    channel.postMessage({ type: "changed" });
    channel.close();
  });
  await hidden();
  assert.equal(await page.getByText("비공개 사유").count(), 0);
});
