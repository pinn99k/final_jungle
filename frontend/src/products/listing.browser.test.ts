import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-411-4 판매 기준, 입력 수정과 접수 결과를 확인하고 운영자는 사유를 검토한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage();
  page.setDefaultTimeout(12000);
  await page
    .context()
    .addCookies([{ name: "XSRF-TOKEN", value: "test-session", url }]);
  const photo = "public/demo/desk-keyboard.jpg";
  const submission = {
    submissionId: 8,
    name: "무선 키보드",
    status: "PENDING",
    reason: null,
    createdAt: new Date().toISOString(),
  };
  const published = {
    id: 9,
    name: submission.name,
    stock: 3,
    price: 35000,
    imageUrl: "/demo/desk-keyboard.jpg",
  };
  const seller = { id: 1, role: "COMPANY", nickname: "판매자" };
  let member = seller;
  let requests = 0;
  let listed = false;
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const path = new URL(request.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/admin/product-submissions/8/images/0")
      return route.fulfill({ path: photo, contentType: "image/jpeg" });
    if (path === "/api/products" && request.method() === "POST") requests++;
    const data: Record<string, unknown> = {
      "/api/auth/me": member,
      "/api/broadcasts": [],
      "/api/products/choices": {
        kinds: [
          { id: 1, name: "키보드", domain: "전자제품", words: ["키보드"] },
        ],
        colors: [],
      },
      "/api/products/form": {
        name: "기타",
        automaticApproval: listed,
        color: { label: "색상", required: false },
        sizes: null,
        features: [],
        notices: [
          {
            key: "service",
            type: "TEXT",
            label: "상담 전화번호",
            required: true,
            hint: null,
            none: null,
            units: [],
            options: [],
          },
        ],
      },
      "/api/products/popular-tags": [],
      "/api/products": listed ? published : submission,
      "/api/products/mine": listed ? [published] : [],
      "/api/products/mine/submissions": {
        submissions: listed ? [] : [submission],
        nextBefore: null,
      },
      "/api/admin/product-submissions": {
        pagination: { page: 1, pageSize: 50, totalCount: 1 },
        items: [
          {
            id: 8,
            name: submission.name,
            price: published.price,
            seller: seller.nickname,
            description: null,
            kind: null,
            tags: [],
            options: [{ stock: 3, color: null, size: null }],
            facts: { origin: null, features: [], notices: [] },
            photoCount: 1,
            verdict: "RESTRICTED",
            createdAt: submission.createdAt,
          },
        ],
      },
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
  const press = async (label: string | RegExp) => {
    const action = page
      .getByRole("dialog")
      .getByRole("button", { name: label });
    await action.waitFor();
    // 세 단계 확인창은 같은 자리에서 500ms 안에 반복한 누름을 무시한다.
    await page.waitForTimeout(550);
    await action.click();
  };
  for (const width of [390, 1440]) {
    listed = width === 1440;
    member = seller;
    await page.setViewportSize({ width, height: 844 });
    await page.goto(url + "products/new");
    await button("판매 기준 보기").click();
    await page.getByText(/살아있는 동물/).waitFor();
    await fits();
    await button("판매 기준 접기").click();
    if (listed) {
      await page.getByLabel("분야").selectOption("전자제품");
      await page.locator("select[name=kind]").selectOption("1");
    } else {
      await page.getByLabel("분야").selectOption("none");
      await page.getByText(/운영자가 승인한 뒤에만 공개/).waitFor();
    }
    await page.getByRole("button", { name: /기본 정보/ }).click();
    assert.equal(
      await page
        .locator("input[type=file]")
        .evaluate((el) => el === document.activeElement),
      true,
    );
    await page.locator("input[type=file]").setInputFiles(photo);
    await page.getByAltText("대표 사진 미리보기").waitFor();
    const name = page.locator("input[name=name]");
    await name.fill("테스트");
    await name.press("Tab");
    await page.getByText("실제 판매하는 물건의 이름을 적어 주세요.").waitFor();
    await name.fill(submission.name);
    await page.locator("input[name=price]").fill("35000");
    await page.getByLabel("재고 (개)").fill("3");
    const phone = page.getByLabel("상담 전화번호");
    await phone.fill("없음");
    await button("상품 올리기").click();
    await page.getByText(/상담 전화번호를 지역번호와 함께/).waitFor();
    assert.equal(await page.getByRole("dialog").count(), 0);
    await phone.fill("0000-0000");
    await button("상품 올리기").click();
    await page.getByText(/상담 전화번호를 지역번호와 함께/).waitFor();
    await phone.fill("02-000-0000");
    await page.getByLabel("색상 직접 적기").fill("살구색");
    await button("상품 올리기").click();
    await page
      .locator("#stock")
      .getByText(/넣지 않은 말/)
      .waitFor();
    await page.locator("#stock").getByRole("button", { name: "넣기" }).click();
    assert.equal(await page.locator("#stock [role=alert]").count(), 0);
    await page
      .getByText("4 / 4", { exact: true })
      .filter({ visible: true })
      .waitFor();
    await button("상품 올리기").click();
    await press("고치기");
    assert.equal(await name.inputValue(), submission.name);
    await button("상품 올리기").click();
    await press("사진과 이름이 맞아요");
    await press(/원이 맞아요/);
    await page
      .getByText(listed ? /검수를 통과하면 공개돼요/ : /비공개로 접수돼요/)
      .last()
      .waitFor();
    await fits();
    await press("검수 요청하기");
    await page
      .getByText(
        listed
          ? /검수를 통과해 상품이 공개됐어요/
          : /승인 전까지 구매자에게 보이지 않아요/,
      )
      .waitFor();
    await fits();
    member = { id: 2, role: "ADMIN", nickname: "운영자" };
    await page.goto(url + "admin?view=products");
    await page.getByText("판매 조건 확인").waitFor();
    await page.getByRole("button", { name: /검수하기/ }).click();
    await page.getByText(/중고·리퍼 상태와/).waitFor();
    await button("반려 사유 작성").click();
    await page.getByPlaceholder(/중고 상품은 사용 기간/).waitFor();
    await fits();
  }
  assert.equal(requests, 2);
});
