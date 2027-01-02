import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import { sample } from "./sampleModel.ts";

test("T-319-24 방송 구도를 검수하고 T-319-2 생성 실패 뒤에는 사진만 등록한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  page.setDefaultTimeout(15000);
  await page
    .context()
    .addCookies([{ name: "XSRF-TOKEN", value: "test-session", url }]);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const seller = { id: 1, role: "COMPANY", nickname: "판매자" };
  const routes: Record<string, unknown> = {
    "/api/auth/me": seller,
    "/api/broadcasts": [],
    "/api/products/choices": {
      kinds: [{ id: 1, name: "키보드", domain: "전자제품", words: [] }],
      colors: [],
    },
    "/api/products/form": {
      name: "키보드",
      automaticApproval: true,
      color: null,
      sizes: null,
      features: [],
      notices: [],
    },
    "/api/products/popular-tags": [],
    "/api/products": {
      id: 1,
      name: "무선 키보드",
      price: 35000,
      stock: 3,
      imageUrl: "/demo/desk-keyboard.jpg",
    },
    "/api/products/mine": [],
    "/api/products/mine/submissions": { submissions: [], nextBefore: null },
  };
  const parts: number[] = [];
  let fail = false;
  const posts: string[] = [];
  let form = "";
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const req = route.request();
    if (!req.url().startsWith(url)) return route.abort();
    const path = new URL(req.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (req.method() === "POST") posts.push(path);
    if (path === "/api/products/model-preview") {
      parts.push(
        req
          .postDataBuffer()!
          .toString("latin1")
          .match(/name="images"/g)?.length ?? 0,
      );
      if (fail)
        return route.fulfill({
          status: 503,
          json: {
            success: false,
            error: { code: "UNAVAILABLE", message: "생성 실패" },
          },
        });
      return route.fulfill({
        json: {
          success: true,
          data: { model: Buffer.from(sample()).toString("base64") },
        },
      });
    }
    if (path === "/api/products" && req.method() === "POST") {
      form = req.postDataBuffer()!.toString("latin1");
      routes["/api/products/mine"] = [routes[path]];
    }
    if (!(path in routes)) return route.abort();
    return route.fulfill({
      json: { success: true, data: routes[path], error: null },
    });
  });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  await page.goto(url + "products/new");
  await page.getByLabel("분야").selectOption("전자제품");
  await page.locator("select[name=kind]").selectOption("1");
  const photo = "public/demo/desk-keyboard.jpg";
  await page
    .locator("input[accept='image/*']")
    .setInputFiles([photo, photo, photo]);
  const generate = button("사진으로 3D 만들기");
  await generate.click();
  const approved = page.getByLabel("이 3D를 상품에 사용");
  await button("방송 미리보기").click();
  await button("정면").click();
  const preview = page.getByRole("img", { name: /AI 방송 미리보기/ });
  await preview.waitFor();
  const region = (x: number, y: number) =>
    preview.evaluate(
      (el, { x, y }) => {
        const c = el as HTMLCanvasElement;
        const p = c.getContext("2d")!.getImageData(x, y, 500, 54).data;
        return p.reduce((sum, v) => sum + v, 0);
      },
      { x, y },
    );
  const title = await region(610, 100),
    price = await region(610, 545);
  await page.locator("input[name=name]").fill("무선 키보드");
  await page.locator("input[name=price]").fill("35000");
  await page.getByText(/쇼호스트 옆 상품의 방향/).waitFor();
  assert.notEqual(await region(610, 100), title);
  assert.notEqual(await region(610, 545), price);
  for (const direction of ["측면", "후면", "정면"]) {
    await button(direction).click();
    assert.equal(
      await preview.getAttribute("aria-label"),
      "AI 방송 미리보기 · 무선 키보드 · " + direction,
    );
    assert.equal(await button(direction).getAttribute("aria-pressed"), "true");
  }
  assert.ok(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  );
  assert.deepEqual(posts, ["/api/products/model-preview"]);
  assert.equal(await approved.isChecked(), false);
  await approved.check();
  await button("직접 돌려보기").click();
  assert.equal(await approved.isChecked(), true);
  await button("사진만 사용").click();
  // T-319-26 네 방향이 겹치지 않고, 네 번째 입력도 생성 요청에 포함된다.
  await page.locator("input[accept='image/*']").setInputFiles(photo);
  const fourth = page.getByLabel("사진 4 방향");
  assert.equal(await fourth.inputValue(), "오른쪽");
  await fourth.selectOption("후면");
  assert.equal(await page.getByLabel("사진 2 방향").inputValue(), "오른쪽");
  await generate.click();
  const angles = { 정면: 0, 후면: 180, 왼쪽: 270, 오른쪽: 90 };
  const model = page.locator('canvas[aria-label="상품 미리보기 3D"]');
  for (const [direction, angle] of Object.entries(angles)) {
    await button(direction).click();
    assert.equal(await button(direction).getAttribute("aria-pressed"), "true");
    assert.equal(await model.getAttribute("data-yaw"), String(angle));
  }
  assert.deepEqual(parts, [3, 4]);
  await button("사진만 사용").click();
  assert.equal(await fourth.inputValue(), "후면");
  await button("4번째 사진 빼기").click();
  assert.equal(await page.getByLabel("사진 2 방향").inputValue(), "측면");
  // T-319-30 생성이 끝나기 전에 취소해도 뒤늦은 결과가 등록에 쓰이면 안 된다.
  await page.evaluate(() => {
    const timeout = AbortSignal.timeout;
    AbortSignal.timeout = (ms) => {
      if (ms === 210_000) document.body.dataset.modelTimeout = String(ms);
      return timeout.call(AbortSignal, ms);
    };
    const send = window.fetch.bind(window);
    window.fetch = (input, init) => {
      if (String(input) !== "/api/products/model-preview")
        return send(input, init);
      document.body.dataset.pendingModel = "yes";
      return new Promise<Response>((_, reject) => {
        init?.signal?.addEventListener(
          "abort",
          () => {
            document.body.dataset.pendingModel = "cancelled";
            window.fetch = send;
            AbortSignal.timeout = timeout;
            reject(init.signal?.reason);
          },
          { once: true },
        );
      });
    };
  });
  await generate.click();
  await page.locator('body[data-pending-model="yes"]').waitFor();
  assert.equal(
    await page.locator("body").getAttribute("data-model-timeout"),
    "210000",
  );
  await button("사진만 사용").click();
  await page.locator('body[data-pending-model="cancelled"]').waitFor();
  assert.equal(await approved.count(), 0);
  fail = true;
  await generate.click();
  await page.getByText(/3D를 만들지 못했어요/).waitFor();
  assert.equal(await approved.count(), 0);
  assert.equal(await preview.count(), 0);
  await page.getByAltText("대표 사진 미리보기").waitFor();
  await page.getByLabel("재고 (개)").fill("3");
  await button("상품 올리기").click();
  for (const name of [/사진과 이름이 맞아요/, /원이 맞아요/, /검수 요청하기/]) {
    const next = page.getByRole("dialog").getByRole("button", { name });
    await next.waitFor();
    // 등록 확인창이 같은 위치에서 반 초 안에 반복한 누름을 막는다.
    await page.waitForTimeout(550);
    await next.click();
  }
  await page.getByText(/검수를 통과해 상품이 공개됐어요/).waitFor();
  assert.equal(form.match(/name="images"/g)?.length, 3);
  assert.ok(!form.includes('name="model"'));
  assert.deepEqual(errors, []);
});
