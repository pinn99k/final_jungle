import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { chromium, type Browser, type Page } from "playwright-core";
import { createServer, type ViteDevServer } from "vite";

const MAIL = /[\w.-]+@[\w-]+\.\w+|mailto:/;

let browser: Browser;
let server: ViteDevServer;
let url: string;

before(async () => {
  browser = await chromium.launch({ channel: "chrome" });
  server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  await server.listen();
  url = server.resolvedUrls!.local[0];
});
after(async () => {
  await server?.close();
  await browser?.close();
});

/** 캐시도 쿠키도 없는 로그인하지 않은 브라우저. 화면이 서버에 물은 주소를 모은다. */
async function visit(t: TestContext, path: string) {
  const context = await browser.newContext();
  t.after(() => context.close());
  const page = await context.newPage();
  const asked: string[] = [];
  await page.route("**/*", (route) => {
    const request = new URL(route.request().url());
    if (!request.href.startsWith(url)) return route.abort();
    if (!request.pathname.startsWith("/api/")) return route.continue();
    asked.push(request.pathname + request.search);
    if (request.pathname === "/api/products/kinds")
      return route.fulfill({
        json: { success: true, data: [], error: null },
      });
    return route.fulfill({
      status: 401,
      json: {
        success: false,
        data: null,
        error: { code: "UNAUTHORIZED", message: "로그인해 주세요." },
      },
    });
  });
  await page.goto(url + path, { waitUntil: "networkidle" });
  return { page, asked };
}

const heading = (page: Page, name: string) =>
  page.getByRole("heading", { level: 1, name, exact: true });

const openAll = async (page: Page) => {
  for (const summary of await page.locator("main summary").all()) {
    await summary.click();
  }
};

const addresses = (asked: string[]) => [...new Set(asked)].sort();

test("T-370-7 로그인하지 않고 바로 들어와 답을 펼쳐도, 서버에는 다른 화면에서도 묻는 것만 묻는다", async (t) => {
  const terms = await visit(t, "terms");
  await heading(terms.page, "이용약관").waitFor();
  const help = await visit(t, "help");
  await heading(help.page, "고객센터").waitFor();
  await openAll(help.page);
  assert.equal(await help.page.locator("main details[open]").count(), 13);
  await help.page.waitForLoadState("networkidle");
  // 눌러서 생긴 요청은 networkidle이 다시 기다리지 않아 잠깐 더 본다.
  await help.page.waitForTimeout(1000);

  t.diagnostic(`/help ${addresses(help.asked).join(" ")}`);
  t.diagnostic(`/terms ${addresses(terms.asked).join(" ")}`);
  assert.deepEqual(addresses(help.asked), addresses(terms.asked));
  assert.deepEqual(addresses(help.asked), [
    "/api/auth/me",
    "/api/products/kinds",
  ]);
});

test("T-370-9 고객센터에는 맨 아래까지 받지 못하는 메일 주소가 없고, 다른 화면의 맨 아래에는 그대로다", async (t) => {
  const { page } = await visit(t, "help");
  await heading(page, "고객센터").waitFor();
  await openAll(page);
  const shown = await page.locator("body").innerText();
  assert.match(shown, /문의하기는 준비하고 있어요/);
  assert.match(await page.locator("footer").innerText(), /운영 살구/);
  assert.doesNotMatch(await page.locator("body").innerHTML(), MAIL);

  // 주소를 새로 열지 않고 옮겨 가도 맨 아래가 따라 바뀐다.
  await page.locator("footer").getByRole("link", { name: "이용약관" }).click();
  await heading(page, "이용약관").waitFor();
  assert.match(
    await page.locator("footer").innerText(),
    /운영 살구 · 문의 salgu@tcomuse\.test/,
  );
});

test("T-370-8 실제 화면의 맨 아래에서 같은 창으로 고객센터에 간다", async (t) => {
  const { page } = await visit(t, "terms");
  await page.locator("footer").getByRole("link", { name: "고객센터" }).click();
  await heading(page, "고객센터").waitFor();
  assert.equal(new URL(page.url()).pathname, "/help");
  assert.equal(page.context().pages().length, 1);
});

test("T-370-10 글 안의 링크를 누르면 있는 화면에 도착한다", async (t) => {
  const { page } = await visit(t, "help");
  await heading(page, "고객센터").waitFor();
  const links = page.locator("main article a");
  assert.equal(await links.count(), 3);
  for (const [name, path, title] of [
    ["개인정보 처리방침 보기", "/privacy", "개인정보 처리방침"],
    ["내 주문", "/orders", "내 주문"],
    ["자세한 것은 개인정보 처리방침", "/privacy", "개인정보 처리방침"],
  ]) {
    await t.test(name, async (t) => {
      const { page } = await visit(t, "help");
      await heading(page, "고객센터").waitFor();
      await openAll(page);
      await page
        .locator("main")
        .getByRole("link", { name, exact: true })
        .click();
      await page.waitForURL((to) => to.pathname === path, { timeout: 5000 });
      await heading(page, title).waitFor({ timeout: 5000 });
      assert.equal(await page.getByText("없는 화면이에요.").count(), 0);
    });
  }
});
