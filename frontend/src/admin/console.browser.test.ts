import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-393-1 운영 업무를 전환하고 최근 종료 기록을 찾아 리포트와 연결한다", async (t) => {
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage();
  page.setDefaultTimeout(6500);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const titles = [
    "연말 홈카페 라이브",
    "데스크 셋업 기획전",
    "겨울 니트 신상품",
    "주말 한정 키친웨어",
    "신년 다이어리 세트",
    "오후의 디저트",
    "무선 이어폰 특집",
    "홈트레이닝 첫걸음",
  ];
  const records = titles.map((title, i) => ({
    id: 823 - i,
    title,
    endedAt: new Date(Date.UTC(2026, 11, 30, 10 - i, 32 - i * 4)).toISOString(),
    endReason: i === 1 ? "OPERATOR" : i === 3 ? "TIME_LIMIT" : "HOST",
    endNote: i === 1 ? "같은 표현을 반복해 방송 종료" : null,
    replay: i === 1 ? "NONE" : i === 2 ? "DELETED" : "DELETABLE",
  }));
  let fail = false;
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const path = new URL(request.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (path === "/api/auth/me")
      return ok({ role: "ADMIN", nickname: "운영자", id: 1 });
    if (path === "/api/broadcasts")
      return ok([
        {
          id: 901,
          title: "오늘의 라이브",
          startedAt: records[0].endedAt,
          hostNickname: "살구",
          product: null,
          categories: [],
          kindIds: [],
        },
      ]);
    if (path === "/api/admin/broadcasts/ended")
      return fail ? route.abort() : ok(records);
    if (path === "/api/admin/broadcasts/speech-warnings")
      return ok([
        {
          broadcastId: 822,
          kind: "PROFANITY",
          word: "테스트",
          spokenAt: records[2].endedAt,
          releasedAt: records[1].endedAt,
          releasedBy: "ENDED",
        },
      ]);
    if (path === "/api/admin/speech-settings")
      return ok({ serverEnabled: true, enabled: true, revision: 0 });
    return route.abort();
  });
  const nav = page.getByRole("navigation", { name: "운영 업무" });
  const change = async (name: string) =>
    nav.getByRole("link", { name }).click();
  const search = page.getByLabel("방송 검색");
  const rows = page.locator(".ended-table tbody tr");
  for (const width of [390, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.goto(url);
    await page.getByRole("link", { name: "끝난 방송" }).click();
    await search.waitFor();
    await change("방송 중");
    await page
      .getByRole("button", { name: "오늘의 라이브 방송 끝내기" })
      .click();
    await page.getByLabel("끝내는 이유").fill("작성 중");
    await change("끝난 방송");
    await search.waitFor();
    await page.evaluate(() => document.fonts.ready);
    assert.equal(await rows.count(), 8);
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
    await page.getByLabel("종료 시각").selectOption("oldest");
    assert.match(await rows.first().innerText(), /#816/);
    await page.getByLabel("종료 사유").selectOption("OPERATOR");
    assert.equal(await rows.count(), 1);
    await search.fill("기획전");
    await page.getByText("걸린 말 1번").click();
    await page.getByText(/비속어 “테스트”/).waitFor();
    await change("방송 중");
    assert.equal(await page.getByLabel("끝내는 이유").inputValue(), "작성 중");
    await change("끝난 방송");
    assert.equal(await search.inputValue(), "기획전");
    await search.fill("#823");
    await page.getByText("조건에 맞는 방송이 없어요.").waitFor();
    await page.getByRole("button", { name: "초기화" }).click();
    await search.fill("#822");
    assert.equal(await rows.count(), 1);
    assert.equal(
      await rows.getByRole("link").getAttribute("href"),
      "/broadcasts/822/report",
    );
    fail = true;
    await page.getByRole("button", { name: "새로고침" }).click();
    await page.getByText(/갱신 지연/).waitFor();
    assert.equal(await rows.count(), 1);
    fail = false;
    await page.getByRole("button", { name: "새로고침" }).click();
    await page.getByText(/자동 갱신/).waitFor();
    await page.reload();
    await search.waitFor();
  }
  assert.deepEqual(errors, []);
});
