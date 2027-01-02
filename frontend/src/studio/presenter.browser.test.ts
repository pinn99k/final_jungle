import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import { sample } from "../products/sampleModel.ts";

function silence() {
  // 브라우저의 실제 디코더와 재생 완료 처리를 거치도록 0.1초짜리 WAV를 만든다.
  const wav = Buffer.alloc(44 + 1600);
  wav.write("RIFF");
  wav.writeUInt32LE(wav.length - 8, 4);
  wav.write("WAVEfmt ", 8);
  wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20);
  wav.writeUInt16LE(1, 22);
  wav.writeUInt32LE(8000, 24);
  wav.writeUInt32LE(16000, 28);
  wav.writeUInt16LE(2, 32);
  wav.writeUInt16LE(16, 34);
  wav.write("data", 36);
  wav.writeUInt32LE(wav.length - 44, 40);
  return wav.toString("base64");
}

test("T-318-4 T-318-5 T-318-8 T-318-10 T-318-11 음성과 모델이 실패해도 승인한 최신 대본으로만 방송을 예약한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  page.setDefaultTimeout(30000);
  page.setDefaultNavigationTimeout(60000);
  await page.context().addCookies([{ name: "XSRF-TOKEN", value: "demo", url }]);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const item = {
    id: 4,
    name: "무선 키보드",
    price: 35000,
    stock: 3,
    imageUrl: "/demo/desk-keyboard.jpg",
    extraImageUrls: [
      "/demo/desk-mouse.jpg",
      "/demo/desk-preview.jpg",
      "/demo/desk-wrist-rest.jpg",
    ],
  };
  const other = { ...item, id: 5, name: "다른 상품", price: 12800 };
  const modelUrl =
    "/api/products/images/11111111-2222-3333-4444-555555555555?format=glb";
  const glb = Buffer.from(sample());
  const fresh = {
    ...item,
    id: 6,
    name: "새 상품",
    imageUrl: "/api/products/images/aa",
    extraImageUrls: ["/api/products/images/bb", "/api/products/images/cc"],
  };
  const freshUrl = "/api/products/images/aa?format=glb";
  let stored = false;
  let generates = 0;
  let saves = 0;
  let voiceFails = true;
  let models = 0;
  const spoken: string[] = [];
  const bookings: unknown[] = [];
  const routes: Record<string, unknown> = {
    "/api/auth/me": { id: 7, role: "COMPANY", nickname: "판매자" },
    "/api/products/mine": [
      { ...item, modelUrl },
      other,
      fresh,
      { ...item, id: 7, name: "품절 상품", stock: 0 },
    ],
    "/api/products/6": fresh,
    "/api/ai-broadcasts/availability": {
      open: true,
      leadMinutes: 1440,
      testing: false,
    },
    "/api/products/5": other,
    "/api/products/4": item,
    "/api/broadcasts": [],
    "/api/notifications/unread-count": { count: 0 },
  };
  const show = {
    id: 318,
    title: "AI 방송",
    status: "SCHEDULED",
    aiHosted: true,
    hostId: 7,
    products: [other],
    startedAt: null,
    endsAt: null,
    sound: { off: false, version: 0, note: null },
  };
  const actions: string[] = [];
  const entrusted = {
    ...show,
    id: 491,
    title: "AI에게 맡긴 방송",
    ai: { step: "WRITING", startsAt: null },
  };
  routes["/api/broadcasts/mine"] = [show, entrusted];
  routes["/api/broadcasts/491"] = entrusted;
  routes["/api/ai-broadcasts/491"] = { ...entrusted, step: entrusted.ai.step };
  routes["/api/broadcasts/318"] = show;
  routes["/api/broadcasts/318/ingest"] = null;
  routes["/api/broadcasts/318/start"] = {};
  routes["/api/broadcasts/318/current-product"] = { productId: 5 };
  routes["/api/broadcasts/318/end"] = {};
  await page.routeWebSocket("**/ws", (s) => s.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const req = route.request();
    if (!req.url().startsWith(url)) return route.abort();
    const path = new URL(req.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    const fail = () =>
      route.fulfill({
        status: 503,
        json: {
          success: false,
          error: { code: "UNAVAILABLE", message: "일시 중단" },
        },
      });
    if (req.url() === url + modelUrl.slice(1)) {
      models++;
      if (models === 1) return fail();
      return route.fulfill({ body: glb, contentType: "model/gltf-binary" });
    }
    if (req.url() === url + freshUrl.slice(1)) {
      assert.ok(stored);
      return route.fulfill({ body: glb, contentType: "model/gltf-binary" });
    }
    if (path.startsWith("/api/products/images/")) {
      return route.fulfill({
        path: "public/demo/desk-keyboard.jpg",
        contentType: "image/jpeg",
      });
    }
    if (path === "/api/products/model-preview") {
      assert.equal(new URL(req.url()).search, "?silhouette=true");
      assert.equal(req.method(), "POST");
      generates++;
      if (generates === 1) return fail();
      return route.fulfill({
        json: { success: true, data: { model: glb.toString("base64") } },
      });
    }
    if (path === "/api/products/6/model") {
      assert.equal(req.method(), "PUT");
      assert.ok(req.postDataBuffer()?.includes(glb));
      assert.equal(req.headers()["x-xsrf-token"], "demo");
      saves++;
      stored = true;
      routes["/api/products/mine"] = [
        { ...item, modelUrl },
        other,
        { ...fresh, modelUrl: freshUrl },
      ];
      return route.fulfill({ json: { success: true, data: null } });
    }
    if (path === "/api/products/presenter-voice") {
      spoken.push(req.postDataJSON().text);
      if (voiceFails) return fail();
      return route.fulfill({
        json: { success: true, data: { audio: silence() } },
      });
    }
    if (path === "/api/broadcasts" && req.method() === "POST") {
      bookings.push(req.postDataJSON());
      return fail();
    }
    if (path.startsWith("/api/broadcasts/318/") && req.method() === "POST") {
      actions.push(path.split("/").at(-1)!);
      if (path.endsWith("/start")) show.status = "LIVE";
      if (path.endsWith("/end")) show.status = "ENDED";
    }
    if (!(path in routes)) return route.abort();
    return route.fulfill({ json: { success: true, data: routes[path] } });
  });
  await page.addInitScript(() => {
    navigator.mediaDevices.getUserMedia = async () => {
      sessionStorage.setItem("camera", "opened");
      throw new Error("기기를 열면 안 됩니다.");
    };
    // 같은 장면에 실제로 그린 방향 문구와 사진 주소를 짝지어 확인한다.
    const ctx = CanvasRenderingContext2D.prototype;
    const labels = new WeakMap<HTMLCanvasElement, string>();
    const scenes: string[] = [];
    ctx.drawImage = new Proxy(ctx.drawImage, {
      apply(draw, target, args) {
        const result = Reflect.apply(draw, target, args);
        const label = labels.get(target.canvas);
        if (label && args[0] instanceof HTMLImageElement) {
          scenes.push(label + ":" + new URL(args[0].src).pathname);
          document.documentElement.dataset.scenes = JSON.stringify(scenes);
        }
        return result;
      },
    });
    const fill = ctx.fillText;
    ctx.fillText = function (...args) {
      if (args[0].startsWith("상품 사진 · ") || args[0] === "대표 사진")
        labels.set(this.canvas, args[0]);
      if (
        this.canvas.width === 1280 &&
        this.canvas.height === 720 &&
        [
          "AI 쇼호스트",
          "무선 키보드",
          "35,000원",
          "다른 상품",
          "12,800원",
        ].includes(args[0])
      ) {
        const root = document.documentElement;
        root.dataset.drawn = (root.dataset.drawn ?? "") + args[0] + "|";
      }
      return fill.apply(this, args);
    };
  });
  await page.goto(url + "studio");
  const fits = () =>
    page.evaluate(() => document.documentElement.scrollWidth <= innerWidth);
  const enter = page.getByRole("link", { name: "AI 방송하기", exact: true });
  await enter.waitFor();
  assert.ok(await fits());
  assert.equal(
    await page
      .getByRole("link", { name: "AI에게 맡기기", exact: true })
      .count(),
    0,
  );
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const choose = async (name: RegExp) => {
    await page.getByRole("button", { name }).click();
    await button("상품 확인하기").click();
  };
  await enter.click();
  await page.getByRole("button", { name: /품절 상품/ }).waitFor();
  assert.ok(await fits());
  assert.ok(await button("상품 확인하기").isDisabled());
  await choose(/무선 키보드/);
  const approve = page.getByRole("checkbox", { name: /대본과 상품 방향/ });
  const start = button("AI 방송 켜기");
  await page.getByText(/등록된 3D를 열지 못했어요/).waitFor();
  assert.equal(await button("사진으로 방송하기").count(), 0);
  assert.equal(await start.count(), 0);
  await button("다시 불러오기").click();
  await button("이 3D로 진행").click();
  await page.getByRole("link", { name: "예약 방송", exact: true }).waitFor();
  await button("즉시 방송").click();
  assert.equal(models, 2);
  assert.equal(generates, 0);
  await button("대본 미리보기").click();
  await page.getByText(/음성과 화면을 재생하지 못했어요/).waitFor();
  assert.ok(await approve.isDisabled());
  assert.ok(await start.isDisabled());
  voiceFails = false;
  await button("대본 미리보기").click();
  await approve.check();
  assert.ok(await start.isEnabled());
  const scenes = () =>
    page.evaluate(() => JSON.parse(document.documentElement.dataset.scenes!));
  assert.equal(await page.locator("html").getAttribute("data-scenes"), null);
  const canvas = page.locator("canvas").first();
  const colors = () =>
    canvas.evaluate((el) => {
      const ctx = (el as HTMLCanvasElement).getContext("2d")!;
      return [15, 145].map((x) =>
        Array.from(ctx.getImageData(x, x === 15 ? 160 : 550, 1, 1).data),
      );
    });
  const fashion = await colors();
  const card = page.getByRole("combobox", { name: /진행자 카드/ });
  await card.selectOption("appliance");
  assert.ok(await start.isDisabled());
  assert.ok(!(await approve.isChecked()));
  await page
    .getByText("화면을 준비하는 중", { exact: true })
    .waitFor({ state: "hidden" });
  const navy = await colors();
  assert.notDeepEqual(navy[0], fashion[0]);
  assert.notDeepEqual(navy[1], fashion[1]);
  const painted = () => page.locator("html").getAttribute("data-drawn");
  assert.match((await painted())!, /AI 쇼호스트\|무선 키보드\|35,000원/);
  assert.ok(await fits());
  await button("대본 미리보기").click();
  await approve.check();
  await page.locator("#line-0").fill("다시 확인한 상품입니다.");
  assert.ok(await start.isDisabled());
  assert.ok(!(await approve.isChecked()));
  await page.getByLabel("1번째 상품 방향").selectOption("후면");
  await button("대본 미리보기").click();
  await approve.check();
  assert.equal(spoken.at(-3), "다시 확인한 상품입니다.");
  assert.deepEqual(bookings, []);
  await start.click();
  await page.getByText(/방송을 준비하지 못했어요/).waitFor();
  assert.equal(bookings.length, 1);
  assert.deepEqual(bookings[0], {
    title: "무선 키보드 · AI 쇼호스트",
    hostId: 7,
    productIds: [4],
    aiHosted: true,
  });
  await page.goto(url + "studio/presenter");
  await choose(/새 상품/);
  await page.getByLabel("사진 1 방향").selectOption({ label: "후면" });
  await button("사진으로 3D 만들기").click();
  await page.getByText(/3D를 만들지 못했어요/).waitFor();
  assert.ok(await button("사진으로 진행").isEnabled());
  await button("3D 다시 만들기").click();
  await button("후면").click();
  assert.equal(await button("후면").getAttribute("aria-pressed"), "true");
  assert.equal(saves, 0);
  assert.ok(await fits());
  await button("이 3D를 상품에 연결").click();
  await button("즉시 방송").click();
  await button("대본 미리보기").waitFor();
  assert.ok(await start.isDisabled());
  assert.equal(saves, 1);
  await page.reload();
  await choose(/새 상품/);
  await button("이 3D로 진행").click();
  await button("즉시 방송").click();
  await button("대본 미리보기").click();
  await approve.check();
  assert.equal(saves, 1);
  assert.equal(generates, 2);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto(url + "products/5/presenter");
  await button("사진으로 방송하기").click();
  await button("대본 미리보기").click();
  await approve.check();
  // 같은 네 장이라도 3D가 없는 상품의 추가 사진은 세부 사진일 수 있다.
  assert.deepEqual(
    await scenes(),
    Array(3).fill("대표 사진:" + other.imageUrl),
  );
  assert.match((await painted())!, /AI 쇼호스트\|다른 상품\|12,800원/);
  assert.doesNotMatch((await painted())!, /무선 키보드|35,000원/);
  // 다른 창에서 모델을 연결하면 사진 방송 승인으로 시작하지 않는다.
  routes["/api/products/mine"] = [{ ...other, modelUrl }];
  await start.click();
  await page.getByText(/상품 정보가 바뀌었어요/).waitFor();
  assert.equal(await approve.isChecked(), false);
  assert.equal(bookings.length, 1);
  routes["/api/products/mine"] = [other];
  assert.ok(await fits());
  assert.equal(models, 2);
  // 같은 탭에서 다른 화면을 들렀다 돌아오면 상세 조회에 이전 판매가가 남아 있다.
  await page
    .getByRole("link", { name: "내 상품", exact: true })
    .first()
    .click();
  await page.waitForURL(url + "products");
  other.price = 16900;
  other.extraImageUrls = [];
  await page.getByRole("link", { name: "다른 상품 AI 방송" }).click();
  await page.getByText(/사진이 세 장 이상 필요해요/).waitFor();
  await button("사진으로 방송하기").click();
  await page.locator('canvas[aria-label*="16,900원"]').waitFor();
  await button("대본 미리보기").click();
  await approve.check();
  assert.match(spoken.slice(-3).join(" "), /16,?900/);
  // T-318-10 두 방송 모두 aiHosted지만 맡긴 방송은 직접 송출하지 않는다.
  await page.goto(url + "studio/491");
  await page.waitForURL(url + "studio/ai/491", { timeout: 10000 });
  await page.getByText(/AI가 대본을 쓰고 있어요/).waitFor();
  assert.equal(await start.count(), 0);
  // T-318-10 예약 응답을 잃어도 내 방송으로 들어가 재승인한 뒤 기존 번호로 시작한다.
  await page.goto(url + "studio/318");
  await button("사진으로 방송하기").click();
  await button("대본 미리보기").waitFor();
  assert.ok(await start.isDisabled());
  assert.ok(!(await approve.isChecked()));
  await button("대본 미리보기").click();
  await approve.check();
  await start.click();
  await button("시청자 화면 열기").waitFor();
  assert.equal(bookings.length, 1);
  assert.deepEqual(actions, ["ingest", "start", "current-product"]);
  // 송출 창과 별개로 다시 들어온 창은 종료만 한다.
  await page.reload();
  await button("방송 끝내기").click();
  await button("끝내기").click();
  await page.getByText("방송이 끝났어요.", { exact: true }).waitFor();
  assert.deepEqual(actions, ["ingest", "start", "current-product", "end"]);
  assert.equal(
    await page.evaluate(() => sessionStorage.getItem("camera")),
    null,
  );
  assert.deepEqual(errors, []);
});

test("T-318-13 여러 상품을 확인한 뒤 예약 대본으로 넘기고 즉시 방송 조건을 구분한다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  page.setDefaultTimeout(30000);
  page.setDefaultNavigationTimeout(60000);
  await page.context().addCookies([{ name: "XSRF-TOKEN", value: "demo", url }]);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const modelUrl = "/api/products/images/abcd?format=glb";
  const first = {
    id: 10,
    name: "무선 키보드",
    imageUrl: "/demo/desk-keyboard.jpg",
    extraImageUrls: [],
    stock: 3,
    price: 39000,
    modelUrl,
  };
  const second = {
    id: 20,
    name: "손목 받침대",
    imageUrl: "/demo/desk-wrist-rest.jpg",
    extraImageUrls: [],
    stock: 0,
    price: 12000,
  };
  const third = {
    ...second,
    id: 30,
    name: "마우스",
    stock: 5,
    imageUrl: "/demo/desk-mouse.jpg",
  };
  const products = [first, second, third];
  const scheduled = {
    id: 322,
    title: "저녁 방송",
    products: [first, second],
    status: "SCHEDULED",
    step: "WRITING",
    startsAt: "2035-04-05T12:00:00Z",
    late: false,
    script: null,
    questions: null,
  };
  let open = true;
  let unavailable = false;
  let reads = 0;
  const sent: {
    path: string;
    data: { productIds: number[]; title: string; startsAt: string };
  }[] = [];
  const routes: Record<string, unknown> = {
    "/api/auth/me": { id: 7, role: "COMPANY", nickname: "판매자" },
    "/api/products/mine": products,
    "/api/products/10": first,
    "/api/products/20": second,
    "/api/products/30": third,
    "/api/broadcasts/mine": [],
    "/api/broadcasts": [],
    "/api/ai-broadcasts": scheduled,
    "/api/ai-broadcasts/322": scheduled,
    "/api/notifications/unread-count": { count: 0 },
  };
  await page.routeWebSocket("**/ws", () => {});
  await page.route("**/*", (route) => {
    const req = route.request();
    if (!req.url().startsWith(url)) return route.abort();
    const path = new URL(req.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (req.method() === "POST") sent.push({ path, data: req.postDataJSON() });
    if (req.url() === url + modelUrl.slice(1)) {
      reads++;
      return route.fulfill({
        body: Buffer.from(sample()),
        contentType: "model/gltf-binary",
      });
    }
    if (path === "/api/ai-broadcasts/availability") {
      if (unavailable)
        return route.fulfill({
          status: 503,
          json: {
            success: false,
            error: { code: "UNAVAILABLE", message: "일시 중단" },
          },
        });
      return route.fulfill({
        json: {
          success: true,
          data: { open, leadMinutes: 1440, testing: false },
        },
      });
    }
    if (!(path in routes)) return route.abort();
    return route.fulfill({ json: { success: true, data: routes[path] } });
  });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const select = (name: RegExp) => page.getByRole("button", { name }).click();
  const reserve = page.getByRole("link", { name: "예약 방송", exact: true });
  const fits = () =>
    page.evaluate(() => document.documentElement.scrollWidth <= innerWidth);

  await page.goto(url + "studio");
  await page.getByRole("link", { name: "AI 방송하기", exact: true }).click();
  await select(/무선 키보드/);
  await select(/손목 받침대/);
  assert.ok(await fits());
  await button("상품 확인하기").click();
  await page.getByText("상품 1 / 2").waitFor();
  await button("이 3D로 진행").click();
  await page.getByText("상품 2 / 2").waitFor();
  await button("사진으로 진행").click();
  await reserve.waitFor();
  assert.ok(await fits());
  assert.equal(await button("즉시 방송").count(), 0);
  assert.equal(reads, 1);
  assert.equal(sent.length, 0);
  await reserve.click();
  assert.deepEqual(new URL(page.url()).searchParams.getAll("product"), [
    "10",
    "20",
  ]);
  await page.getByLabel("방송 제목").fill("저녁 방송");
  await page.locator('input[name="startsAt"]').fill("2035-04-05T21:00");
  await button("맡기기").click();
  await page.waitForURL(url + "studio/ai/322");
  await page.getByText(/AI가 대본을 쓰고 있어요/).waitFor();
  assert.equal(sent.length, 1);
  assert.equal(sent[0].path, "/api/ai-broadcasts");
  assert.deepEqual(sent[0].data.productIds, [10, 20]);
  assert.equal(sent[0].data.title, "저녁 방송");
  assert.equal(
    Date.parse(sent[0].data.startsAt),
    Date.parse(scheduled.startsAt),
  );

  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto(url + "studio/presenter");
  await select(/손목 받침대/);
  await button("상품 확인하기").click();
  await button("사진으로 진행").click();
  await reserve.waitFor();
  assert.equal(await button("즉시 방송").count(), 0);
  await button("상품 변경").click();
  await select(/손목 받침대/);
  await select(/마우스/);
  unavailable = true;
  await button("상품 확인하기").click();
  await button("사진으로 진행").click();
  await button("다시 확인하기").waitFor();
  assert.ok(await button("즉시 방송").isEnabled());
  unavailable = false;
  open = false;
  await button("다시 확인하기").click();
  await page.getByText(/지금은 예약 방송을 받지 않아요/).waitFor();
  assert.equal(await reserve.count(), 0);
  assert.ok(await button("예약 방송").isDisabled());
  assert.ok(await fits());
  await button("즉시 방송").click();
  await button("대본 미리보기").waitFor();
  assert.equal(sent.length, 1);
  assert.deepEqual(errors, []);
});
