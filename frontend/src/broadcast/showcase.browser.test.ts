import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-399-3 홈과 프로필, 상품, 내 방송에서 종료 화면으로 이동한다", async (t) => {
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage({
    viewport: { width: 320, height: 710 },
    reducedMotion: "reduce",
  });
  page.setDefaultTimeout(6000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  page.on("console", (e) => {
    if (e.text().includes("same key")) errors.push(e.text());
  });
  const now = new Date().toISOString();
  const product = {
    id: 11,
    name: "무선 키보드",
    companyId: 2,
    companyNickname: "살구상점",
    imageUrl: "/demo/desk-keyboard.jpg",
    price: 30000,
    soldOut: false,
    extraImageUrls: [],
    origin: null,
    notices: [],
    features: [],
    description: null,
    broadcasts: [],
    options: [{ id: 3, color: null, size: null, stock: 3 }],
  };
  const show = {
    id: 501,
    title: "책상 꾸미기",
    companyId: 2,
    companyNickname: product.companyNickname,
    hostId: 4,
    hostNickname: "소이",
    startedAt: now,
    endedAt: now,
    productCount: 1,
    imageUrl: product.imageUrl,
    status: "ENDED",
    endReason: "HOST",
    endNote: null,
    stars: null,
    replay: "DELETABLE",
    replayAvailable: true,
  };
  const profile = { broadcasts: [show], products: [product], nextBefore: null };
  const responses: Record<string, unknown> = {
    "/api/auth/me": null,
    "/api/broadcasts": [],
    "/api/products": { products: [], nextBefore: null },
    "/api/products/kinds": [],
    "/api/broadcasts/mine": [show],
    "/api/broadcasts/501": {
      ...show,
      recorded: true,
      speechToText: false,
      sound: { off: false, version: 0, note: null },
      notice: null,
      current: null,
      playbackUrl: null,
      products: [{ ...product, introduced: false }],
    },
    "/api/broadcasts/501/like": { count: 0, mine: false },
    "/api/broadcasts/501/chats": [],
    "/api/broadcasts/501/timeline": {
      availability: "PREPARING",
      marks: [],
      replay: null,
    },
    "/api/products/11": product,
    "/api/profiles/2": {
      ...profile,
      role: "COMPANY",
      nickname: show.companyNickname,
    },
    "/api/profiles/4": {
      ...profile,
      role: "SHOWHOST",
      nickname: show.hostNickname,
    },
  };
  let filtered = false;
  let unavailable = true;
  let empty = false;
  await page.routeWebSocket("**/ws", (ws) => ws.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const address = route.request().url();
    if (!address.startsWith(url)) return route.abort();
    const { pathname, searchParams } = new URL(address);
    if (!pathname.startsWith("/api/")) return route.continue();
    let data = responses[pathname];
    if (pathname === "/api/broadcasts/replays") {
      if (unavailable)
        return route.fulfill({
          status: 503,
          json: {
            success: false,
            data: null,
            error: {
              code: "INTERNAL_ERROR",
              message: "잠시 뒤 다시 시도해 주세요.",
            },
          },
        });
      if (empty)
        return route.fulfill({
          json: { success: true, data: [], error: null },
        });
      filtered ||= searchParams.get("productId") === "11";
      data = [
        show,
        {
          ...show,
          id: 502,
          title: "작업실 정리",
          hostId: 2,
          hostNickname: show.companyNickname,
        },
      ];
    }
    if (data === undefined) return route.abort();
    return route.fulfill({ json: { success: true, data, error: null } });
  });
  const fits = async () =>
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
  const link = (name: string) => page.getByRole("link", { name, exact: true });
  await page.goto(url);
  const list = page.getByRole("region", { name: "최근 방송 다시보기" });
  const retry = page.getByRole("button", {
    name: "다시보기 목록 다시 불러오기",
  });
  await retry.waitFor();
  unavailable = false;
  await retry.press("Enter");
  await list.getByText(show.title).waitFor();
  await fits();
  assert.equal(
    await list.getByRole("link", { name: "쇼호스트 소이 프로필" }).count(),
    1,
  );
  assert.equal(
    await list.locator("li").last().locator('a[href^="/profiles/"]').count(),
    1,
  );
  await list.getByRole("button", { name: "다음 방송" }).click();
  await list.getByRole("button", { name: "이전 방송" }).click();
  await list.locator('a[href="/broadcasts/501"]').press("Enter");
  await page.getByText("녹화 영상을 준비하고 있어요.").waitFor();
  assert.equal(
    await page.getByRole("button", { name: "전체 다시보기" }).count(),
    0,
  );
  await link("쇼호스트 소이 프로필").click();
  await page.getByRole("heading", { name: "소개한 상품" }).waitFor();
  await fits();
  const tabs = page.getByRole("navigation", { name: "프로필 메뉴" });
  const sellerProfile = link("살구상점 판매자 프로필 보기");
  await sellerProfile.getByText("판매자 프로필 보기").waitFor();
  const box = await sellerProfile.boundingBox();
  assert.ok(box && box.height >= 44);
  await sellerProfile.getByText("판매자 프로필 보기").click();
  await page.getByRole("heading", { name: "살구상점" }).waitFor();
  await link("소이 쇼호스트 프로필 보기").press("Enter");
  await page.getByRole("heading", { name: "소이" }).waitFor();
  await tabs.getByRole("link", { name: "다시보기" }).press("Enter");
  await page
    .getByRole("list", { name: "방송 다시보기" })
    .getByText(show.title)
    .waitFor();
  assert.equal(await page.getByText(product.name).count(), 0);
  assert.equal(await sellerProfile.getAttribute("href"), "/profiles/2");
  await sellerProfile.getByText("살구상점").click();
  await page.getByRole("heading", { name: "살구상점" }).waitFor();
  await page.goBack();
  await sellerProfile.waitFor();
  await tabs.getByRole("link", { name: "소개한 상품" }).click();
  await page.getByText(product.name).waitFor();
  assert.equal(await page.getByText(show.title).count(), 0);
  await page.getByText(product.name).click();
  await page.getByText("지난 방송 1개 더 보기").click();
  await page.getByText("작업실 정리").waitFor();
  await page.getByText("지난 방송 접기").click();
  assert.ok(filtered);
  await fits();
  const sellerPage = link("살구상점 판매자 페이지로 가기");
  await sellerPage.getByText("판매자 페이지로 가기").waitFor();
  assert.equal(await sellerPage.getAttribute("href"), "/profiles/2");
  assert.ok((await sellerPage.boundingBox())!.height >= 44);
  await sellerPage.getByText("판매자 페이지로 가기").click();
  await page.getByRole("heading", { name: "판매 상품" }).waitFor();
  responses["/api/broadcasts/501/timeline"] = {
    availability: "READY",
    marks: [],
    replay: { url: "/test.m3u8", durationMs: 60000 },
  };
  await page.getByText(show.title).click();
  await page.getByRole("button", { name: "전체 다시보기" }).waitFor();
  await fits();
  responses["/api/auth/me"] = { id: 4, role: "SHOWHOST", nickname: "소이" };
  await page.goto(url + "studio");
  await link(show.title + " 다시보기").waitFor();
  await fits();
  assert.equal(
    await page.locator('a[href="/broadcasts/501/report"]').count(),
    1,
  );
  await link(show.title + " 다시보기").click();
  await page.getByRole("button", { name: "전체 다시보기" }).waitFor();
  empty = true;
  await page.goto(url + "products/11");
  await page.getByText("지금은 이 상품을 소개하는 방송이 없어요.").waitFor();
  assert.equal(
    await page.getByRole("region", { name: "이 상품 방송 다시보기" }).count(),
    0,
  );
  responses["/api/profiles/2"] = {
    ...profile,
    nickname: "살구상점",
    role: "COMPANY",
    broadcasts: [
      {
        ...show,
        endedAt: null,
        hostNickname: "아주긴이름을쓰는진행자",
        title: "아주 긴 방송 제목입니다 ".repeat(7),
      },
    ],
  };
  await page.goto(url + "profiles/2");
  await page.getByText("방송 들어가기").waitFor();
  await fits();
  await link("아주긴이름을쓰는진행자 쇼호스트 프로필 보기").click();
  await page.getByRole("heading", { name: "소이" }).waitFor();
  await page.goBack();
  await tabs.getByRole("link", { name: "다시보기" }).click();
  await page.getByText("지금 볼 수 있는 다시보기가 없어요.").waitFor();
  await tabs.getByRole("link", { name: "판매 상품" }).click();
  await page.getByText(product.name).waitFor();

  responses["/api/broadcasts/501"] = {
    ...show,
    status: "LIVE",
    endedAt: null,
    endReason: null,
    playbackUrl: null,
    sound: { off: false, version: 0, note: null },
    current: null,
    products: [product],
  };
  await page.goto(url + "broadcasts/501");
  await page.getByText("영상 없이 진행 중", { exact: true }).waitFor();
  await link("판매자 살구상점 프로필").waitFor();
  assert.equal(
    await page
      .locator(".viewer-stage")
      .getByText("살구상점", { exact: true })
      .count(),
    1,
  );
  await fits();

  // 다른 기기에서 첫 방송을 삭제한 다음 상품을 더 보고, 두 번째 방송은 탭을 열어 둔 채 만료된다.
  await page.clock.install();
  let removed = 0;
  let tailRequests = 0;
  let hiddenLast = false;
  const shows = [
    show,
    { ...show, id: 502, title: "만료될 방송" },
    { ...show, id: 503, title: "남은 방송" },
  ];
  const items = Array.from({ length: 33 }, (_, index) => ({
    ...product,
    id: 33 - index,
    name: `소개 상품 ${33 - index}`,
  }));
  await page.route("**/api/profiles/4*", (route) => {
    const before = new URL(route.request().url()).searchParams.get("before");
    if (before !== null) tailRequests++;
    const products = items
      .slice(removed, hiddenLast ? -1 : undefined)
      .filter((item) => before === null || item.id < Number(before));
    return route.fulfill({
      json: {
        success: true,
        error: null,
        data: {
          nickname: show.hostNickname,
          role: "SHOWHOST",
          broadcasts: shows.slice(removed),
          remainingVersion: before === null ? String(hiddenLast) : null,
          products: products.slice(0, 30),
          nextBefore: products.length > 30 ? products[29].id : null,
        },
      },
    });
  });
  await page.goto(url + "profiles/4");
  const item = (id: number) => page.locator(`a[href="/products/${id}"]`);
  await item(33).waitFor();
  removed = 1;
  await page.getByRole("button", { name: "상품 더 보기" }).click();
  await item(1).waitFor();
  await item(33).waitFor({ state: "detached" });
  assert.equal(await page.locator('a[href="/broadcasts/501"]').count(), 0);
  assert.equal(await page.locator(".product-card").count(), 32);
  const poll = async () => {
    const first = page.waitForResponse(
      (response) => response.url() === url + "api/profiles/4",
    );
    await page.clock.fastForward(31000);
    await (await first).finished();
  };
  const loaded = tailRequests;
  await poll();
  await poll();
  assert.equal(tailRequests, loaded);
  // 최근 방송과 앞 30개가 그대로여도 오래된 방송에만 있던 상품을 내린다.
  hiddenLast = true;
  await poll();
  await item(1).waitFor({ state: "detached" });
  assert.equal(await page.locator(".product-card").count(), 31);
  assert.equal(tailRequests, loaded + 1);
  hiddenLast = false;
  await poll();
  await item(1).waitFor();
  removed = 2;
  await page.clock.fastForward(31000);
  await item(32).waitFor({ state: "detached" });
  assert.equal(await page.locator('a[href="/broadcasts/502"]').count(), 0);
  assert.equal(await page.locator(".product-card").count(), 31);
  assert.equal(await item(1).count(), 1);
  assert.deepEqual(errors, []);
});
