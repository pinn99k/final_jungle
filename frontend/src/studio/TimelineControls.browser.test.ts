import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import type { TimelineSettings } from "../api/timeline";
import type { Chapter } from "../api/chapters";
import type { CurrentProduct } from "../api/broadcasts";

test("T-401-18 진행자가 상품·목차를 교정하고 AI 타임라인을 꺼도 기록이 남는다", async (t) => {
  const browser = await chromium.launch({
    channel: "chrome",
    args: [
      "--use-fake-device-for-media-stream",
      "--use-fake-ui-for-media-stream",
    ],
  });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage({
    viewport: { width: 1440, height: 900 },
    hasTouch: true,
    isMobile: true,
  });
  page.setDefaultTimeout(12000);
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.name));
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  const path = "/api/broadcasts/401";
  let hostId = 17;
  const state: TimelineSettings = {
    enabled: true,
    autoSwitch: false,
    revision: "first",
    speechAvailable: true,
    stopReason: null,
    analyzing: false,
    waiting: 2,
    lastCaptionMs: 94000,
    lastExcludedMs: null,
    topics: ["가격·할인", "소재·성분", "사이즈", "색상", "배송·교환·환불"],
    lastAnalysis: {
      productId: 1,
      topics: ["가격·할인"],
      action: "NONE",
      offsetMs: 87000,
    },
  };
  const current: CurrentProduct = {
    productId: 1,
    offsetMs: 92000,
    eventId: 9,
    endedMs: null,
  };
  const marks: Chapter[] = [
    { topic: "가격·할인", productId: 1, offsetMs: 87000, manual: false },
  ];
  const products = [
    "피치 소프트 니트",
    "울 코트",
    "여러 색상과 사이즈가 있는 한겨울용 초경량 패딩",
  ].map((name, i) => ({
    id: i + 1,
    name,
    price: 158000,
    imageUrl: "/demo/" + ["knit", "coat", "padding"][i] + ".svg",
    introduced: i === 0,
    material: null,
    sizeGuide: null,
    care: null,
    options: [],
  }));
  const title = "겨울 신상품과 라이브 단독 구성";
  let calls = 0;
  let reject = false;
  let unavailable = false;
  let failedQuery = "/timeline/settings";
  let forbidden = "";
  const updates: unknown[] = [];
  await page.route("**/*", async (route) => {
    const req = route.request();
    if (!req.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(req.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    const endpoint = pathname.replace(path, "");
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (endpoint.startsWith("/timeline/")) calls++;
    if (req.method() === "POST") {
      if (endpoint === "/timeline/settings") {
        const body = req.postDataJSON();
        updates.push(body);
        if (reject)
          return route.fulfill({
            status: 409,
            json: {
              success: false,
              data: null,
              error: {
                code: "INVALID_STATE",
                message: "설정을 다른 창에서 변경했어요.",
              },
            },
          });
        Object.assign(state, body, { revision: "next" });
        return ok(null);
      }
      if (endpoint === "/current-product") {
        assert.equal(req.postDataJSON().eventId, current.eventId);
        Object.assign(current, {
          eventId: current.eventId + 1,
          endedMs: null,
          productId: req.postDataJSON().productId,
          offsetMs: 98000,
        });
        products.find(
          (product) => product.id === current.productId,
        )!.introduced = true;
        return ok(current);
      }
      if (endpoint === "/current-product/end") {
        assert.equal(req.postDataJSON().eventId, current.eventId);
        Object.assign(current, {
          eventId: current.eventId + 1,
          endedMs: 107000,
        });
        return ok(current);
      }
      if (endpoint === "/timeline/marks") {
        const { productId, topic, original, eventId } = req.postDataJSON();
        if (original) {
          const index = marks.findIndex(
            (row) => row.offsetMs === original.offsetMs,
          );
          assert.deepEqual(marks[index], original);
          marks.splice(index, 1);
        } else {
          assert.equal(eventId, current.eventId);
          assert.equal(req.postDataJSON().revision, state.revision);
          assert.ok(state.enabled);
          assert.equal(productId, current.productId);
        }
        const record = {
          productId,
          topic,
          offsetMs: original?.offsetMs ?? 102000,
          manual: true,
        };
        marks.unshift(record);
        return ok(record);
      }
      if (endpoint === "/timeline/marks/remove") {
        assert.deepEqual(req.postDataJSON(), marks[0]);
        marks.shift();
        return ok(null);
      }
      return ok(null);
    }
    if (forbidden && endpoint === forbidden)
      return route.fulfill({
        status: 403,
        json: {
          success: false,
          data: null,
          error: { code: "FORBIDDEN", message: "진행 권한이 없어요." },
        },
      });
    if (endpoint === failedQuery && unavailable)
      return route.fulfill({
        status: 503,
        json: {
          success: false,
          data: null,
          error: {
            code: "INTERNAL_ERROR",
            message: "분석 상태를 확인할 수 없어요.",
          },
        },
      });
    const answers: Record<string, unknown> = {
      "/api/auth/me": { id: 17, nickname: "상점", role: "COMPANY" },
      "/api/broadcasts/mine": [{ id: 401, title, status: "LIVE", hostId }],
      "": {
        id: 401,
        aiHosted: false,
        title,
        status: "LIVE",
        products,
        current,
        companyNickname: "상점",
        startedAt: new Date(Date.now() - 98000).toISOString(),
        endsAt: new Date(Date.now() + 3600000).toISOString(),
        endReason: null,
        playbackUrl: null,
        recorded: false,
        speechToText: false,
        sound: { off: false, version: 0, note: null },
        notice: null,
      },
      "/timeline/settings": state,
      "/timeline/marks": { marks, introductions: [current] },
      "/chats": [],
      "/live-metrics": {
        viewerCount: 18,
        likeCount: 12,
        orderCount: 2,
        salesAmount: 316000,
      },
      "/speech-listening": {
        listening: false,
        speechToText: false,
        revision: 1,
      },
      "/speech-warnings": { version: 0, open: [], released: null },
      "/like": { count: 12, mine: false },
    };
    return ok(answers[endpoint] ?? null);
  });
  const open = () => page.goto(url + "studio/401");
  const button = (name: string | RegExp) =>
    page.getByRole("button", { name, exact: true });
  const toggle = page.getByRole("switch", { name: "AI 타임라인" });
  const recording = (checked: boolean) =>
    page.getByRole("switch", { name: "AI 타임라인", checked }).waitFor();
  await open();
  await recording(true);
  const timer = page.getByRole("timer", { name: "방송 경과 시간" });
  await timer.waitFor();
  assert.match(await timer.innerText(), /^\d+:\d{2}$/);
  await page.getByText(/자동 종료/).waitFor();
  await page.locator(".host-analysis").getByText("피치 소프트 니트").waitFor();
  await page.getByText("분석 대기 · 자막 2개").waitFor();
  await t.test(
    "T-401-83 음소거 중에도 이미 받은 자막은 분석하고 음성 연결과 구분해 표시한다",
    async () => {
      await button("마이크 끄기").click();
      await page.getByText("분석 대기 · 자막 2개").waitFor();
      state.waiting = 0;
      await page.evaluate(() =>
        document.dispatchEvent(new Event("visibilitychange")),
      );
      await page
        .locator(".host-status")
        .getByText(/마이크 꺼짐/)
        .waitFor();
      await recording(true);
      await button("마이크 켜기").click();
      await page.getByText("음성 연결 대기").waitFor();
      assert.equal(updates.length, 0);
    },
  );
  await t.test(
    "T-401-19 데스크톱, 태블릿, 휴대폰에서 조작 영역이 겹치지 않는다",
    async () => {
      for (const [width, height] of [
        [1440, 900],
        [1280, 720],
        [1024, 768],
        [844, 390],
        [768, 1024],
        [320, 568],
        [390, 844],
      ]) {
        await page.setViewportSize({ width, height });
        await page
          .locator('.host-list li[aria-current="true"]')
          .getByText("158,000원")
          .waitFor();
        const box = await toggle.boundingBox();
        assert.ok(box && box.width >= 44 && box.height >= 44);
        const pause = await button("자유 토크").boundingBox();
        assert.ok(pause && pause.width >= 44 && pause.height >= 44);
        const next = await button(/^다음 상품/).boundingBox();
        assert.ok(next && pause.x + pause.width <= next.x);
        const layout = await page.evaluate(() => {
          const rect = (selector: string) =>
            document.querySelector(selector)!.getBoundingClientRect();
          return {
            pageWidth: document.body.scrollWidth,
            camera: rect(".stage-camera").right,
            left: rect(".host-timeline").left,
            right: rect(".host-timeline").right,
            chat: rect(".stage-chat").left,
            actions: rect(".stage-actions").bottom,
            panel: rect(".host-panel").top,
          };
        });
        assert.ok(layout.pageWidth <= width);
        if (width >= 1024) {
          assert.ok(
            layout.camera <= layout.left && layout.right <= layout.chat,
          );
        } else {
          assert.ok(layout.actions <= layout.panel + 1);
        }
      }
    },
  );
  await button("울 코트 소개하기").click();
  await page.locator(".stage-current").getByText("울 코트").waitFor();
  await button("주제 추가").tap();
  await page.keyboard.press("Escape");
  assert.ok(
    await button("주제 추가").evaluate(
      (node) => node === document.activeElement,
    ),
  );
  await button("주제 추가").press("Enter");
  await button("사이즈").tap();
  await button(/^목차 2/).click();
  await page.getByText("직접 · 울 코트").waitFor();
  await page.getByText(/상품 소개 이력/).click();
  await page.getByText(/1:38 – 소개 중/).waitFor();
  await button("1:27 가격·할인 수정").click();
  const popup = page.getByRole("dialog");
  await popup.waitFor();
  for (const control of await popup.locator("button, select").all()) {
    const bounds = await control.boundingBox();
    assert.ok(bounds && bounds.width >= 44 && bounds.height >= 44);
  }
  await popup.getByRole("combobox", { name: "상품" }).selectOption("2");
  await popup.getByRole("combobox", { name: "주제" }).selectOption("색상");
  await button("수정 저장").click();
  await button("1:27 색상 수정").waitFor();
  assert.deepEqual(marks[0], {
    productId: 2,
    offsetMs: 87000,
    manual: true,
    topic: "색상",
  });
  await toggle.click();
  await recording(false);
  assert.deepEqual(updates, [
    { enabled: false, autoSwitch: false, revision: "first" },
  ]);
  assert.equal(await button("주제 추가").count(), 0);
  await button("1:27 색상 수정").click();
  await button("삭제").click();
  await button("취소").click();
  await page.keyboard.press("Escape");
  assert.equal(marks.length, 2);
  await button("1:27 색상 수정").click();
  await button("삭제").click();
  await button("삭제하기").click();
  await button(/^목차 1/).waitFor();
  assert.equal(marks.length, 1);
  await toggle.click();
  await button("취소").click();
  assert.equal(updates.length, 1);
  reject = true;
  await toggle.click();
  await button("기록 켜기").click();
  await page.getByText("설정을 다른 창에서 변경했어요.").waitFor();
  await recording(false);
  reject = false;
  await toggle.click();
  await button("기록 켜기").click();
  await recording(true);
  assert.deepEqual(updates.at(-1), {
    enabled: true,
    autoSwitch: false,
    revision: "next",
  });
  await t.test(
    "T-401-75 처음 안내를 확인한 뒤에는 상품을 바꾸지 않고 한 번에 끄고 다시 켠다",
    async () => {
      await toggle.press("Space");
      await recording(false);
      assert.equal(await button("주제 추가").count(), 0);
      assert.equal(current.eventId, 10);
      await toggle.tap();
      await recording(true);
      assert.equal(await popup.count(), 0);
      assert.equal(current.eventId, 10);
      assert.equal(marks.length, 1);
      assert.equal(updates.length, 5);
    },
  );
  await button(/^상품 3/).click();
  await t.test(
    "T-401-78 휴대폰에서 목록을 내려도 스위치에 닿고 다른 창에서 다시 켜면 오래된 추가를 막는다",
    async () => {
      for (const [width, height] of [
        [320, 568],
        [667, 375],
        [844, 390],
        [390, 844],
      ]) {
        await page.setViewportSize({ width, height });
        await page.locator(".host-list li").last().scrollIntoViewIfNeeded();
        for (const control of [toggle, button(/^상품 3/), button(/^목차 1/)]) {
          const bounds = await control.boundingBox();
          assert.ok(
            bounds && bounds.y >= 0 && bounds.y + bounds.height <= height,
            `${width} × ${height} ${JSON.stringify(bounds)}`,
          );
          assert.ok(
            await control.evaluate((node) => {
              const { x, y, width, height } = node.getBoundingClientRect();
              return node.contains(
                document.elementFromPoint(x + width / 2, y + height / 2),
              );
            }),
            String(width),
          );
        }
      }
      await button("주제 추가").tap();
      await popup.waitFor();
      state.revision = "other-window";
      await page.evaluate(() =>
        document.dispatchEvent(new Event("visibilitychange")),
      );
      await popup.getByText(/기록 설정이 바뀌었어요/).waitFor();
      assert.ok(await button("사이즈").isDisabled());
      await page.keyboard.press("Escape");
      assert.equal(marks.length, 1);
    },
  );
  await button("울 코트 설명 끝내기").click();
  await page.getByText("소개 중인 상품이 없어요").waitFor();
  assert.equal(await button("주제 추가").isDisabled(), true);
  await t.test(
    "T-401-85 소개를 끝낸 뒤에도 이전 상품의 분석이 끝나기 전까지 상태가 보인다",
    async () => {
      const refresh = () =>
        page.evaluate(() =>
          document.dispatchEvent(new Event("visibilitychange")),
        );
      state.waiting = 1;
      await refresh();
      await page.getByText("분석 대기 · 자막 1개").waitFor();
      state.waiting = 0;
      state.analyzing = true;
      await refresh();
      await page.getByText("AI 분석 중", { exact: true }).waitFor();
      assert.ok(await button("주제 추가").isDisabled());
      state.analyzing = false;
      await refresh();
      await page.getByText("소개할 상품을 선택하면 기록을 시작해요.").waitFor();
    },
  );
  await t.test(
    "T-401-31 진행 권한이 사라지면 이전 분석과 수정 창을 숨기고 AI 연결이 없어도 기록을 끌 수 있다",
    async () => {
      for (const endpoint of ["/timeline/settings", "/timeline/marks"]) {
        await button(/^목차 1/).click();
        await button("1:42 사이즈 수정").click();
        await popup.waitFor();
        forbidden = endpoint;
        await page.evaluate(() =>
          document.dispatchEvent(new Event("visibilitychange")),
        );
        await page
          .getByText("이 방송의 타임라인을 관리할 수 없어요.")
          .waitFor();
        assert.equal(await popup.count(), 0);
        assert.equal(await page.getByText(/최근 분석/).count(), 0);
        forbidden = "";
        failedQuery = endpoint;
        unavailable = true;
        const failed = page.waitForResponse(
          (res) => res.url().endsWith(endpoint) && res.status() === 503,
        );
        await button("다시 확인").click();
        await failed;
        await page
          .getByText("이 방송의 타임라인을 관리할 수 없어요.")
          .waitFor();
        await page.waitForFunction(() =>
          document.querySelector(".host-timeline button:enabled"),
        );
        assert.equal(await popup.count(), 0);
        assert.equal(await page.getByText(/최근 분석/).count(), 0);
        unavailable = false;
        state.stopReason = "UNAVAILABLE";
        await button("다시 확인").click();
        await page.getByText("AI 연결 중단").waitFor();
        await recording(true);
        assert.equal(await popup.count(), 0);
      }
      failedQuery = "/timeline/settings";
      await toggle.click();
      await recording(false);
    },
  );
  await t.test(
    "T-401-20 설정 오류와 기기 연결 중단을 구분하고 위탁 기업에는 진행자용 정보를 요청하지 않는다",
    async () => {
      unavailable = true;
      await open();
      await page.getByText("타임라인 설정을 읽지 못했어요.").waitFor();
      unavailable = false;
      Object.assign(state, {
        enabled: false,
        autoSwitch: false,
        stopReason: "UNAVAILABLE",
      });
      await button("다시 확인").click();
      await recording(false);
      assert.ok(await toggle.isDisabled());
      assert.ok(await button("울 코트 다시 소개").isEnabled());
      Object.assign(state, {
        enabled: true,
        autoSwitch: false,
        speechAvailable: false,
        stopReason: null,
      });
      await open();
      await page.getByText("음성 인식 꺼짐").waitFor();
      await toggle.click();
      await recording(false);
      const before = calls;
      hostId = 81;
      await open();
      await page.getByText("쇼호스트에게 맡긴 방송").waitFor();
      assert.equal(await button("자유 토크").count(), 0);
      assert.equal(await button("자유 토크 시작").count(), 0);
      assert.equal(await toggle.count(), 0);
      assert.equal(
        await page.locator('video[aria-label="내 카메라"]').count(),
        0,
      );
      assert.equal(calls, before);
    },
  );
  await t.test(
    "T-401-86 마지막 상품을 먼저 소개해도 첫 상품의 실제 소개 이력을 표시한다",
    async () => {
      hostId = 17;
      Object.assign(state, {
        enabled: false,
        stopReason: null,
        speechAvailable: true,
      });
      Object.assign(current, {
        productId: 3,
        eventId: 21,
        offsetMs: 80000,
        endedMs: 96000,
      });
      products[2].introduced = true;
      products[0].introduced = false;
      await open();
      await button("첫 상품 소개").waitFor();
      assert.ok(await button("피치 소프트 니트 소개하기").isEnabled());
      products[0].introduced = true;
      await open();
      await button("첫 상품 다시 소개").waitFor();
      assert.ok(await button("피치 소프트 니트 다시 소개").isEnabled());
    },
  );
  await t.test(
    "T-401-86 설명 끝내기를 연달아 눌러도 첫 상품으로 넘어가지 않는다",
    async () => {
      current.endedMs = null;
      await open();
      await button("설명 끝내기").click();
      const restart = button("첫 상품 다시 소개");
      await restart.click();
      await page.getByText("소개 중인 상품이 없어요").waitFor();
      await page.waitForTimeout(550);
      assert.equal(current.productId, 3);
      await restart.click();
      await page
        .locator(".stage-current")
        .getByText("피치 소프트 니트")
        .waitFor();
      assert.equal(current.productId, 1);
    },
  );
  await t.test(
    "T-460-1 첫 상품에서 소개만 끝내고 선택 없이 방송하다 원하는 상품을 다시 소개한다",
    async () => {
      const before = current.eventId;
      const revision = state.revision;
      await button("자유 토크").tap();
      await page.getByText("소개 중인 상품이 없어요").waitFor();
      assert.equal(current.productId, 1);
      assert.equal(current.eventId, before + 1);
      assert.notEqual(current.endedMs, null);
      assert.equal(state.revision, revision);
      await open();
      await page.getByText("소개 중인 상품이 없어요").waitFor();
      assert.equal(await button("자유 토크").count(), 0);
      await page.getByText("자유 토크 중", { exact: true }).waitFor();
      await button("피치 소프트 니트 다시 소개").click();
      await page
        .locator(".stage-current")
        .getByText("피치 소프트 니트")
        .waitFor();
      assert.equal(current.endedMs, null);
      await button("자유 토크 시작").tap();
      await page.getByText("자유 토크 중", { exact: true }).waitFor();
      assert.equal(current.productId, 1);
      assert.notEqual(current.endedMs, null);
    },
  );
  assert.deepEqual(errors, []);
});
