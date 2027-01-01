import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { type Browser, chromium } from "playwright-core";
import { createServer, type ViteDevServer } from "vite";

let server: ViteDevServer;
let browser: Browser;

before(async () => {
  server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  await server.listen();
  browser = await chromium.launch({ channel: "chrome" });
});
after(async () => {
  await browser?.close();
  await server?.close();
});

const forms = [
  {
    name: "건강기능식품",
    key: "foodType",
    label: "식품 유형",
    none: "건강기능식품이에요",
  },
  {
    name: "건강용품",
    key: "permit",
    label: "의료기기나 의약외품 허가번호",
    none: "의료기기나 의약외품이 아니에요",
  },
];

async function setup(t: TestContext, width: number) {
  const url = server.resolvedUrls!.local[0];
  const context = await browser.newContext({
    viewport: { width, height: 844 },
  });
  t.after(() => context.close());
  const page = await context.newPage();
  page.setDefaultTimeout(10000);
  await page
    .context()
    .addCookies([{ name: "XSRF-TOKEN", value: "test-session", url }]);
  const seller = { id: 1, role: "COMPANY", nickname: "시연 상점" };
  const posts: Buffer[] = [];
  const submission = {
    submissionId: 8,
    name: "비타민 정제",
    status: "PENDING",
    reason: null,
    createdAt: new Date().toISOString(),
  };
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname, searchParams } = new URL(request.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    if (request.method() === "POST") posts.push(request.postDataBuffer()!);
    const kind = Number(searchParams.get("kindId"));
    const form = forms[kind - 1];
    const data: Record<string, unknown> = {
      "/api/auth/me": seller,
      "/api/broadcasts": [],
      "/api/products/choices": {
        kinds: ["비타민", "혈압계", "가방"].map((name, i) => ({
          id: i + 1,
          name,
          domain: "시연",
          words: [name],
        })),
        colors: [],
      },
      "/api/products/form": {
        name: form?.name ?? "기타",
        automaticApproval: kind === 3,
        color: null,
        sizes: null,
        features: [],
        notices: form
          ? [
              {
                ...form,
                type: "TEXT",
                required: true,
                options: [],
                units: [],
                hint: null,
              },
            ]
          : [],
      },
      "/api/products/popular-tags": [],
      "/api/products": submission,
      "/api/products/mine": [],
      "/api/products/mine/submissions": {
        submissions: [submission],
        nextBefore: null,
      },
    };
    if (!(pathname in data)) return route.abort();
    return route.fulfill({
      json: { success: true, data: data[pathname], error: null },
    });
  });
  const open = async (kind: string) => {
    await page.goto(url + "products/new");
    await page.getByLabel("분야").selectOption("시연");
    await choose(kind);
  };
  const choose = (name: string) =>
    page.locator("select[name=kind]").selectOption({ label: name });
  const panel = page.locator("#qualification");
  const dialog = page.getByRole("dialog");
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const fits = async () => {
    assert.ok(
      await page.evaluate(
        () =>
          document.documentElement.scrollWidth <=
          document.documentElement.clientWidth,
      ),
    );
  };
  return { page, open, choose, panel, dialog, button, posts, seller, fits };
}

test("T-418-1 기존 신고증을 확인해야 접수하고 서류 정보는 전송하지 않는다", async (t) => {
  const { page, open, panel, dialog, button, posts, fits } = await setup(
    t,
    1440,
  );
  await open("비타민");
  await page
    .locator("input[type=file]")
    .setInputFiles("public/demo/desk-keyboard.jpg");
  await page.getByAltText("대표 사진 미리보기").waitFor();
  await page.locator("input[name=name]").fill("비타민 정제");
  await page.locator("input[name=price]").fill("12000");
  await page.getByLabel("재고 (개)").fill("4");
  await page.getByLabel("건강기능식품이에요").check();
  await button("상품 올리기").click();
  await panel.getByRole("alert").waitFor();
  assert.equal(posts.length, 0);
  await button("신고증 선택").click();
  await dialog.getByText("모의 승인 완료").waitFor();
  await page.keyboard.press("Escape");
  await dialog.waitFor({ state: "hidden" });
  assert.equal(
    await page.locator("input[name=name]").inputValue(),
    "비타민 정제",
  );
  await page.getByAltText("대표 사진 미리보기").waitFor();
  await button("신고증 선택").click();
  await button("이 신고증 사용하기").click();
  await panel.getByText("모의 확인 완료").waitFor();
  await page
    .getByText("5 / 5", { exact: true })
    .filter({ visible: true })
    .waitFor();
  await button("상품 올리기").click();
  const step = async (name: RegExp) => {
    const el = dialog.getByRole("button", { name });
    await el.waitFor();
    // 연속 클릭을 막는 확인창의 대기 시간이 지나면 다음 단계로 간다.
    await page.waitForTimeout(550);
    await el.click();
  };
  await step(/사진과 이름이 맞아요/);
  await step(/원이 맞아요/);
  await dialog.getByText("DEMO-F-001").waitFor();
  await fits();
  await step(/검수 요청하기/);
  await page.getByText(/승인 전까지 구매자에게 보이지 않아요/).waitFor();
  assert.equal(posts.length, 1);
  const body = posts[0].toString("utf8");
  assert.match(body, /비타민 정제/);
  assert.match(body, /해당 없음/);
  assert.doesNotMatch(body, /DEMO-|신고증|demo-choice|demoProof|qualification/);
});

test("T-418-2 새 모의 신고증은 취소할 수 있고 등록한 기업만 다시 선택한다", async (t) => {
  const { page, open, choose, panel, dialog, button, posts, seller, fits } =
    await setup(t, 390);
  await open("혈압계");
  await button("신고증 등록").click();
  assert.equal(await button("등록하고 사용하기").isDisabled(), true);
  await button("예시 신고증 불러오기").click();
  await dialog.getByText("DEMO-M-001").waitFor();
  await fits();
  await button("취소").click();
  await button("신고증 등록").click();
  await button("예시 신고증 불러오기").click();
  await button("등록하고 사용하기").click();
  await panel.getByText("DEMO-M-001").waitFor();
  await choose("비타민");
  await panel.getByText("건강기능식품 판매업 신고증").waitFor();
  assert.doesNotMatch(await panel.innerText(), /DEMO-M-|확인 완료/);
  await open("혈압계");
  await button("신고증 선택").click();
  await dialog.getByText("모의 승인 완료").waitFor();
  await button("이 신고증 사용하기").click();
  await panel.getByText("DEMO-M-001").waitFor();
  await button("신고증 보기").click();
  await dialog.getByText("시연 상점").waitFor();
  seller.id = 2;
  const other = await page.context().newPage();
  await other.goto(new URL("/demo/desk-keyboard.jpg", page.url()).href);
  await other.evaluate(() =>
    localStorage.setItem("tcomuse-auth-changed", "login"),
  );
  await other.close();
  await page
    .getByText("로그인 정보가 바뀌었어요. 새로고침해 주세요.")
    .waitFor();
  assert.equal(await dialog.count(), 0);
  assert.equal(await panel.count(), 0);
  assert.equal(await button("상품 올리기").count(), 0);
  await open("혈압계");
  await button("신고증 등록").waitFor();
  await page.evaluate(() => {
    Storage.prototype.setItem = () => {
      throw new DOMException("저장 불가", "QuotaExceededError");
    };
  });
  await button("신고증 등록").click();
  await button("예시 신고증 불러오기").click();
  await button("등록하고 사용하기").click();
  await panel.getByText(/이번 상품에만 적용/).waitFor();
  assert.equal(posts.length, 0);
  await fits();
});

test("T-418-3 일반 식품과 일반 용품에는 신고증을 요구하지 않는다", async (t) => {
  const { page, open, choose, panel, button } = await setup(t, 390);
  await open("비타민");
  await button("신고증 선택").click();
  await page.getByLabel("새 신고증 등록").check();
  await button("예시 신고증 불러오기").click();
  await button("등록하고 사용하기").click();
  await panel.getByText("DEMO-F-002").waitFor();
  await page.getByLabel("식품 유형").fill("캔디류");
  await panel.waitFor({ state: "detached" });
  await page.getByLabel("건강기능식품이에요").check();
  await button("신고증 선택").waitFor();
  await choose("혈압계");
  await button("신고증 등록").waitFor();
  await page.getByLabel("의료기기나 의약외품이 아니에요").check();
  await panel.waitFor({ state: "detached" });
  await choose("가방");
  await page.getByText("기타 필수 정보").waitFor();
  assert.equal(await panel.count(), 0);
  await page.getByLabel("분야").selectOption("none");
  await page.getByText(/목록에 없는 종류예요/).waitFor();
  assert.equal(await panel.count(), 0);
});
