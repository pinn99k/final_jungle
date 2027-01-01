import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-393-1 T-420-3 운영 업무를 전환하고 최근 종료 기록을 찾아 리포트와 연결한다", async (t) => {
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
  // Vite가 처음으로 모듈을 준비하는 시간은 화면 조작 대기와 구분한다.
  page.setDefaultNavigationTimeout(30000);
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
    replayHidden: i === 3,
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
    if (path === "/api/admin/broadcasts/ended") {
      if (fail) return route.abort();
      const params = new URL(request.url()).searchParams;
      const term = params.get("q") ?? "";
      const reason = params.get("reason");
      const broadcasts = records.filter(
        (row) =>
          (!reason || reason === row.endReason) &&
          (!term || row.title.includes(term) || term === "#" + row.id),
      );
      if (params.get("oldest") === "true") broadcasts.reverse();
      return ok({
        recordingEnabled: true,
        broadcasts,
        pagination: { page: 1, pageSize: 20, totalCount: broadcasts.length },
        nextBefore: null,
        warnings: [
          {
            broadcastId: 822,
            kind: "PROFANITY",
            word: "테스트",
            spokenAt: records[2].endedAt,
            releasedAt: records[1].endedAt,
            releasedBy: "ENDED",
          },
        ],
      });
    }
    if (path === "/api/admin/broadcasts/speech-warnings") return ok([]);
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
    await rows.nth(7).waitFor();
    assert.equal(await rows.count(), 8);
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
    await page.getByLabel("종료 시각").selectOption("oldest");
    await rows.first().getByRole("rowheader").getByText("#816").waitFor();
    assert.match(await rows.first().innerText(), /#816/);
    await page.getByLabel("종료 사유").selectOption("OPERATOR");
    await rows.nth(1).waitFor({ state: "detached" });
    await rows.getByText("#822").waitFor();
    assert.equal(await rows.count(), 1);
    const searched = page.waitForResponse(
      (response) => new URL(response.url()).searchParams.get("q") === "기획전",
    );
    await search.fill("기획전");
    await searched;
    await page.getByText("걸린 말 1번").click();
    await page.getByText(/비속어 “테스트”/).waitFor();
    await change("방송 중");
    assert.equal(await page.getByLabel("끝내는 이유").inputValue(), "작성 중");
    await change("끝난 방송");
    assert.equal(await search.inputValue(), "기획전");
    await search.fill("#823");
    await page.getByText("조건에 맞는 방송이 없어요.").waitFor();
    const maxTerm = "방송".repeat(100);
    const searchAtLimit = page.waitForResponse(
      (response) => new URL(response.url()).searchParams.get("q") === maxTerm,
    );
    await search.fill(maxTerm + "끝");
    await searchAtLimit;
    assert.equal(await search.inputValue(), maxTerm);
    await page.getByRole("button", { name: "초기화" }).click();
    const searchById = page.waitForResponse(
      (response) => new URL(response.url()).searchParams.get("q") === "#822",
    );
    await search.fill("#822");
    await searchById;
    await rows.nth(1).waitFor({ state: "detached" });
    await rows.getByText("#822").waitFor();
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

test("T-420-4 이전 방송도 새 탭에서 확인하고, 비공개 전환과 재공개를 각각 확인한다", async (t) => {
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const context = await browser.newContext();
  const page = await context.newPage();
  page.setDefaultTimeout(6500);
  // Vite가 처음으로 모듈을 준비하는 시간은 화면 조작 대기와 구분한다.
  page.setDefaultNavigationTimeout(30000);
  const errors: string[] = [];
  context.on("page", (current) =>
    current.on("pageerror", (e) => errors.push(e.message)),
  );
  page.on("pageerror", (e) => errors.push(e.message));
  const endedAt = new Date().toISOString();
  const rows = Array.from({ length: 21 }, (_, i) => ({
    id: 440 - i,
    title: i === 20 ? "겨울 외투 특집" : "가방 기획전 " + i,
    endReason: i === 0 ? "OPERATOR" : "HOST",
    endedAt,
    endNote: null,
    replay: i === 0 ? "NONE" : i === 1 ? "DELETED" : "DELETABLE",
    replayHidden: false,
  }));
  const item = rows[20];
  const changes: string[] = [];
  let fail = true;
  let authorized = true;
  let recordingEnabled = true;
  await context.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await context.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname: path, searchParams: params } = new URL(request.url());
    if (!path.startsWith("/api/")) return route.continue();
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (path === "/api/auth/me")
      return ok({ role: "ADMIN", nickname: "운영자", id: 1 });
    if (path === "/api/admin/broadcasts/ended") {
      if (params.get("paged") !== "true") return ok(rows.slice(0, 20));
      if (!authorized)
        return route.fulfill({
          status: 403,
          json: {
            success: false,
            data: null,
            error: { code: "FORBIDDEN", message: "거부" },
          },
        });
      const scope = params.get("visibility");
      const list = rows.filter(
        (row) =>
          !scope ||
          (row.replay === "DELETABLE" &&
            row.replayHidden === (scope === "PRIVATE")),
      );
      const current = Number(params.get("page"));
      const from = (current - 1) * 20;
      return ok({
        recordingEnabled,
        broadcasts: list.slice(from, from + 20),
        pagination: { page: current, pageSize: 20, totalCount: list.length },
        warnings: [],
      });
    }
    if (
      path === "/api/admin/broadcasts/420/replay-visibility" &&
      request.method() === "PUT"
    ) {
      const { visibility } = request.postDataJSON();
      changes.push(visibility);
      if (fail) {
        fail = false;
        return route.abort();
      }
      item.replayHidden = visibility === "PRIVATE";
      return ok(null);
    }
    if (path === "/api/broadcasts/420")
      return ok({
        ...item,
        status: "ENDED",
        companyNickname: "겨울옷",
        hostNickname: null,
        companyId: null,
        hostId: null,
        startedAt: endedAt,
        recorded: true,
        speechToText: false,
        sound: { off: false, version: 0, note: null },
        notice: null,
        current: null,
        playbackUrl: null,
        products: [],
      });
    if (path === "/api/broadcasts/420/timeline")
      return ok({
        availability: "READY",
        marks: [],
        replay: {
          url: path.replace("timeline", "scenes/full/playlist.m3u8"),
          durationMs: 60000,
        },
      });
    if (path === "/api/broadcasts/420/like")
      return ok({ count: 0, mine: false });
    if (
      [
        "/api/broadcasts",
        "/api/broadcasts/420/chats",
        "/api/admin/broadcasts/speech-warnings",
      ].includes(path)
    )
      return ok([]);
    return route.abort();
  });

  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const records = page.locator(".ended-table tbody tr");
  const itemRow = records.filter({ hasText: item.title });
  const dialog = page.getByRole("dialog");
  const fits = async () =>
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(url + "admin?view=ended");
  await button("다음").waitFor();
  assert.ok(await button("이전").isDisabled());
  assert.equal(await records.count(), 20);
  assert.equal(
    await records
      .first()
      .getByRole("link", { name: /다시보기/ })
      .count(),
    0,
  );
  assert.equal(await records.nth(1).getByRole("button").count(), 0);
  await t.test(
    "T-465-1 T-469-1 끝난 방송을 페이지별로 넘기고 방문한 번호로 돌아간다",
    async () => {
      await page.getByText("전체 21건 중 1–20건").waitFor();
      await button("다음").press("Enter");
      await itemRow.waitFor();
      assert.equal(await records.count(), 1);
      await page.getByText("전체 21건 중 21번째").waitFor();
      await page.getByText("마지막 페이지").waitFor();
      assert.ok(await button("마지막").isDisabled());
      assert.ok(await button("다음").isDisabled());
      await fits();
      await button("이전").click();
      await records.nth(19).waitFor();
      assert.equal(await itemRow.count(), 0);
      await page.setViewportSize({ width: 1440, height: 900 });
      await button("2페이지").click();
      await itemRow.waitFor();
      const nav = page.getByRole("navigation", { name: "운영 업무" });
      await nav.getByRole("link", { name: "방송 중" }).click();
      await nav.getByRole("link", { name: "끝난 방송" }).click();
      await itemRow.waitFor();
      assert.equal(
        await button("2페이지").getAttribute("aria-current"),
        "page",
      );
      await page.setViewportSize({ width: 390, height: 844 });
    },
  );
  const hide = button("겨울 외투 특집 #420 비공개 전환");
  await hide.click();
  await dialog.getByText(/운영자만 볼 수 있어요/).waitFor();
  await fits();
  await button("취소").click();
  assert.deepEqual(changes, []);
  await hide.click();
  await button("비공개로 전환").click();
  await dialog.getByRole("alert").waitFor();
  assert.equal(item.replayHidden, false);
  await button("비공개로 전환").click();
  const publish = button("겨울 외투 특집 #420 재공개");
  await publish.waitFor();
  assert.deepEqual(changes, ["PRIVATE", "PRIVATE"]);
  await button("비공개").click();
  await publish.waitFor();
  assert.equal(await records.count(), 1);
  const replay = itemRow.getByRole("link", { name: /다시보기/ });
  const popup = page.waitForEvent("popup");
  await replay.click();
  const viewer = await popup;
  await viewer.getByRole("button", { name: "전체 다시보기" }).waitFor();
  assert.equal(viewer.url(), url + "broadcasts/420");
  await viewer.close();
  await page.bringToFront();
  await page.setViewportSize({ width: 1440, height: 900 });
  await publish.click();
  await dialog.getByText(/비회원도/).waitFor();
  await fits();
  await button("다시 공개하기").click();
  await page.getByText("조건에 맞는 방송이 없어요.").waitFor();
  assert.deepEqual(changes, ["PRIVATE", "PRIVATE", "PUBLIC"]);
  await button("공개").click();
  await hide.waitFor();
  assert.equal(await records.count(), 19);
  recordingEnabled = false;
  await button("새로고침").click();
  await page.getByText(/서버 녹화가 꺼져/).waitFor();
  assert.equal(await replay.count(), 0);
  assert.ok(await hide.isVisible());
  authorized = false;
  await button("새로고침").click();
  const lost = page.getByText("로그인 정보가 바뀌었어요. 새로고침해 주세요.");
  await lost.waitFor();
  assert.equal(await records.count(), 0);
  authorized = true;
  recordingEnabled = true;
  await page.reload();
  await button("다음").waitFor();
  await button("가방 기획전 2 #438 비공개 전환").click();
  await dialog.waitFor();
  const other = await context.newPage();
  await other.goto(url);
  await other.evaluate(() =>
    localStorage.setItem("tcomuse-auth-changed", String(Date.now())),
  );
  await lost.waitFor();
  assert.equal(await records.count(), 0);
  assert.equal(await dialog.count(), 0);
  await other.close();
  assert.deepEqual(errors, []);
});
