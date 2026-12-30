import assert from "node:assert/strict";
import { test, type TestContext } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import type { LiveBroadcast } from "../../api/broadcasts";
import type { ProductSummary } from "../../api/products";

async function openHome(t: TestContext) {
  const browser = await chromium
    .launch({ channel: "chrome" })
    .catch((error) => {
      // CI에서는 Chrome이 없거나 시작하지 못해도 검사를 실패시킨다.
      if (process.env.CI || !/not found|doesn't exist/i.test(error.message))
        throw error;
      t.skip("Chrome이 설치된 환경에서 실행하세요.");
    });
  if (!browser) return;
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage({
    viewport: { width: 390, height: 844 },
    isMobile: true,
    hasTouch: true,
  });
  page.setDefaultTimeout(10000);
  const broadcasts: LiveBroadcast[] = [];
  const responses: Record<string, unknown> = {
    "/api/auth/me": null,
    "/api/products": { products: [], nextBefore: null },
    "/api/products/kinds": [],
    "/api/broadcasts": broadcasts,
    "/api/broadcasts/1": { playbackUrl: null },
  };
  await page.route("**/*", (route) => {
    const request = route.request().url();
    if (!request.startsWith(url)) return route.abort();
    const { pathname } = new URL(request);
    if (!pathname.startsWith("/api/")) return route.continue();
    if (!(pathname in responses)) return route.abort();
    return route.fulfill({
      json: { success: true, data: responses[pathname], error: null },
    });
  });

  return { page, url, broadcasts, responses };
}

test("T-350-4 폭 390px에서 실방송 아래 모의 방송 네 편의 표시가 각각 보인다", async (t) => {
  const home = await openHome(t);
  if (!home) return;
  const { page, url, broadcasts } = home;
  for (const id of [1, 2]) {
    broadcasts.push({
      id,
      title: "방송 " + id,
      hostNickname: "판매자",
      product: null,
      startedAt: "2026-12-30T00:00:00Z",
      categories: [],
      kindIds: [],
    });
    await page.goto(url);
    const list = page.getByRole("list", {
      name: "모의 방송 목록",
      exact: true,
    });
    await list.waitFor();
    await page.evaluate(() => document.fonts.ready);
    assert.equal(await page.evaluate(() => innerWidth), 390);
    assert.ok(await page.locator(".show-copy h2").isVisible());
    const liveBadge = page
      .locator(".show-byline")
      .getByText("방송 중", { exact: true });
    assert.equal(
      await liveBadge.evaluate((el) => getComputedStyle(el).backgroundColor),
      "rgb(214, 37, 70)",
    );
    const live = page.getByRole("list", { name: "방송 목록", exact: true });
    assert.equal(await live.getByRole("listitem").count(), id);
    const cards = await list.getByRole("listitem").all();
    assert.equal(cards.length, 4);
    const set = list.locator('a[href="/demo/live/set"]');
    assert.match(await set.innerText(), /19,200/);
    const image = set.locator(".show-thumb img");
    assert.equal(await image.getAttribute("src"), "/demo/set.jpg");
    assert.equal(
      await image.evaluate((el) => getComputedStyle(el).objectFit),
      "contain",
    );
    for (const [index, card] of cards.entries()) {
      await card.scrollIntoViewIfNeeded();
      const label = card.getByText("모의 방송", { exact: true });
      // 가로 목록을 넘긴 뒤 글자가 숨거나 다른 요소에 가려졌는지도 확인한다.
      const visible = await label.evaluate((el) => {
        if (
          !el.checkVisibility({
            opacityProperty: true,
            visibilityProperty: true,
          })
        )
          return false;
        const { left, top, width, height } = el.getBoundingClientRect();
        return (
          width > 0 &&
          height > 0 &&
          document.elementFromPoint(left + width / 2, top + height / 2) === el
        );
      });
      assert.ok(
        visible,
        `실방송 ${id}개, 모의 방송 ${index + 1}번째 표시가 가려짐`,
      );
    }
  }
});

test("T-350-6 실제 녹화 장면과 모의 방송 표시, 가운데 검색창과 주 버튼을 확인한다", async (t) => {
  const home = await openHome(t);
  if (!home) return;
  const { page, url } = home;
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto(url);
  const badge = page
    .locator(".show-byline")
    .getByText("모의 방송", { exact: true });
  await badge.waitFor();
  assert.equal(
    await badge.evaluate((el) => getComputedStyle(el).backgroundColor),
    "rgb(31, 30, 33)",
  );
  assert.equal(await badge.locator(".demo-bars").count(), 0);
  assert.ok(await page.locator(".show-copy h2").isVisible());
  assert.deepEqual(
    await page.locator(".show-watch").evaluate((el) => {
      const style = getComputedStyle(el);
      return [style.backgroundColor, style.color];
    }),
    ["rgb(255, 141, 97)", "rgb(43, 29, 23)"],
  );

  for (const [width, expected] of [
    [768, 304],
    [1024, 448],
    [1440, 600],
  ]) {
    await page.setViewportSize({ width, height: 900 });
    const field = await page.getByRole("search").evaluate((el) => {
      const { width, left } = el.getBoundingClientRect();
      return {
        width,
        offset: left + width / 2 - document.body.clientWidth / 2,
      };
    });
    assert.equal(field.width, expected);
    assert.ok(Math.abs(field.offset) <= 1);
  }

  const still = page.locator(".show-still");
  const next = page.getByRole("button", { name: "다음 방송 미리보기" });
  for (const width of [390, 1440]) {
    await page.setViewportSize({ width, height: width === 390 ? 844 : 900 });
    assert.equal(await page.evaluate(() => innerWidth), width);
    for (const name of ["desk-preview", "set", "soap", "toothpaste"]) {
      const label = `${width}px ${name}`;
      assert.equal(await still.getAttribute("src"), `/demo/${name}.jpg`, label);
      await still.evaluate((el) => (el as HTMLImageElement).decode());
      assert.equal(
        await still.evaluate((el) => getComputedStyle(el).objectFit),
        "contain",
        label,
      );
      // 원본 비율을 지켜도 사진 자체가 바깥으로 밀리면 표지에서 잘린다.
      const photo = await page.locator(".show-photo").boundingBox();
      const image = await still.boundingBox();
      assert.ok(photo && image && image.width > 0 && image.height > 0, label);
      assert.ok(
        image.x >= photo.x - 1 &&
          image.y >= photo.y - 1 &&
          image.x + image.width <= photo.x + photo.width + 1 &&
          image.y + image.height <= photo.y + photo.height + 1,
        `${label} 표지가 사진 영역을 벗어남`,
      );
      await next.click();
    }
  }
});

test("T-350-7 라이브와 상품을 나눠 보고 상품 필터와 뒤로 가기를 유지한다", async (t) => {
  const home = await openHome(t);
  if (!home) return;
  const { page, url, broadcasts, responses } = home;
  await page.clock.install();
  const products: ProductSummary[] = Array.from({ length: 6 }, (_, i) => ({
    id: i + 1,
    name: "상품 " + (i + 1),
    companyNickname: "살구",
    price: 1000,
    soldOut: false,
    imageUrl: "/demo/set.jpg",
    broadcastId: null,
  }));
  responses["/api/products"] = { products, nextBefore: null };
  responses["/api/products/kinds"] = [
    { id: 1, category: "생활", name: "비누", domain: "생활" },
  ];
  const nav = page.getByRole("navigation", { name: "주요 메뉴" });
  const tab = (name: string) => nav.getByRole("link", { name, exact: true });
  await page.goto(url + "live");
  await page.getByText("지금은 진행 중인 방송이 없어요.").waitFor();
  assert.equal(await page.locator("main a[href^='/demo/']").count(), 0);
  await page.getByRole("link", { name: "상품 둘러보기" }).click();
  await page.waitForURL(url + "shop");
  const card = (section: string) =>
    page
      .getByRole("region", { name: section, exact: true })
      .locator('a[href="/products/1"]');
  const badge = (section: string) =>
    card(section).getByText("방송 중", { exact: true });
  for (const section of ["인기 상품", "신상품"]) {
    await card(section).waitFor();
    assert.equal(await badge(section).count(), 0);
  }
  // 브라우저가 방송 전의 상품을 보관한 뒤에만 서버 쪽 응답을 바꾼다.
  for (const [width, id] of [
    [390, 1],
    [1440, 2],
  ]) {
    products[0].broadcastId = id;
    broadcasts[0] = {
      id,
      title: "생활용품 방송",
      hostNickname: "진행자",
      product: products[0],
      startedAt: "2026-12-30T00:00:00Z",
      categories: ["생활"],
      kindIds: [1],
    };
    responses["/api/broadcasts/" + id] = { playbackUrl: null };
    await page.setViewportSize({ width, height: 844 });
    await tab("라이브").click();
    await page
      .getByRole("heading", { name: /지금 방송 중\s*1/, level: 1 })
      .waitFor();
    const list = page.getByRole("list", { name: "방송 목록", exact: true });
    await list.locator('a[href="/broadcasts/' + id + '"]').waitFor();
    assert.equal(await tab("라이브").getAttribute("aria-current"), "page");
    assert.deepEqual(
      await list
        .getByRole("link")
        .evaluateAll((nodes) => nodes.map((el) => el.getAttribute("href"))),
      ["/broadcasts/" + id],
    );
    assert.equal(
      await page.locator("main .product-card, main a[href^='/demo/']").count(),
      0,
    );
    await tab("상품").click();
    await page.getByRole("heading", { name: "신상품" }).waitFor();
    assert.equal(await tab("상품").getAttribute("aria-current"), "page");
    assert.equal(
      await page
        .locator("main .live-card, main .showcase, main a[href^='/demo/']")
        .count(),
      0,
    );
    const popular = page.getByRole("region", {
      name: "인기 상품",
      exact: true,
    });
    await badge("인기 상품").waitFor();
    await badge("신상품").waitFor();
    assert.equal(
      await page.locator("main").getByText("방송 중", { exact: true }).count(),
      2,
    );
    await popular.getByRole("link", { name: "생활", exact: true }).click();
    await page.waitForURL(url + "shop?popular=" + encodeURIComponent("생활"));
    await page.goBack();
    await page.waitForURL(url + "live");
    await list.waitFor();
    await tab("홈").click();
    await page.waitForURL(url);
    await badge("신상품").waitFor();
  }

  // 탭을 그대로 둬도 10초마다 방송 목록이 갱신되면 배지가 사라졌다가 다시 붙는다.
  await tab("상품").click();
  await page.waitForURL(url + "shop");
  await badge("인기 상품").waitFor();
  const current = broadcasts[0];
  broadcasts.length = 0;
  products[0].broadcastId = null;
  await page.clock.fastForward(11_000);
  for (const section of ["인기 상품", "신상품"]) {
    await badge(section).waitFor({ state: "detached" });
    await card(section).waitFor();
  }
  broadcasts.push({ ...current, id: 3 });
  products[0].broadcastId = 3;
  await page.clock.fastForward(11_000);
  await badge("인기 상품").waitFor();
  await badge("신상품").waitFor();
});
