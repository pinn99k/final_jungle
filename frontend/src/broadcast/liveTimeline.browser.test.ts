import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";
import type { Broadcast } from "../api/broadcasts";

function broadcast(): Broadcast {
  return {
    id: 373,
    aiHosted: false,
    trial: false,
    title: "생활용품 세트 사용법",
    companyNickname: "살구 상점",
    status: "LIVE",
    startedAt: new Date(Date.now() - 1_200_000).toISOString(),
    endsAt: null,
    endReason: null,
    playbackUrl: "/live.m3u8",
    recorded: true,
    speechToText: true,
    sound: { off: false, version: 0, note: null },
    host: null,
    notice: null,
    current: { productId: 2, eventId: 2, offsetMs: 200_000, endedMs: null },
    products: ["비누", "치약", "생활세트"].map((name, index) => ({
      id: index + 1,
      name,
      imageUrl: "/demo/" + ["soap", "toothpaste", "set"][index] + ".jpg",
      price: 6000 + index * 2000,
      material: null,
      care: null,
      sizeGuide: null,
      introduced: index < 2,
      options: [{ id: index + 1, color: null, size: null, stock: 5 }],
    })),
  };
}

test("T-373-1 지난 장면을 보는 동안 실시간 상품과 채팅 초안을 유지하고 한 번에 복귀한다", async (t) => {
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
    viewport: { width: 390, height: 844 },
    hasTouch: true,
    isMobile: true,
  });
  page.setDefaultTimeout(6000);
  page.setDefaultNavigationTimeout(30_000);
  const live = broadcast();
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  let ready = false;
  let expectedMs = 128000;
  const changes: unknown[] = [];
  const responses: Record<string, unknown> = {
    "/api/auth/me": { id: 1, nickname: "진행자", role: "SHOWHOST" },
    "/api/broadcasts/373": live,
    "/api/broadcasts/373/timeline": {
      availability: "READY",
      marks: [
        { productId: 1, topic: "소재·성분", offsetMs: 128000 },
        { productId: 1, topic: "사이즈", offsetMs: 134000 },
        { productId: 1, topic: "색상", offsetMs: 145347 },
        { productId: 1, topic: "사이즈", offsetMs: 150000 },
        { productId: 1, topic: "무게", offsetMs: 194000 },
        { productId: 1, topic: "크기·길이·두께", offsetMs: 195000 },
      ],
    },
    "/api/broadcasts/373/timeline/settings": {
      enabled: false,
      autoSwitch: false,
      stopReason: null,
      revision: "current",
      speechAvailable: true,
      topics: ["소재·성분", "사이즈"],
      lastCaptionMs: null,
      lastAnalysis: null,
      lastExcludedMs: null,
      waiting: 0,
      analyzing: false,
    },
    "/api/broadcasts/373/timeline/marks": { marks: [], introductions: [] },
    "/api/broadcasts/373/speech-ticket": null,
    "/api/broadcasts/373/speech-warnings": {
      version: 0,
      open: [],
      released: null,
    },
    "/api/broadcasts/373/speech-listening": { listening: true },
    "/api/admin/timeline/key": false,
    "/api/admin/timeline/373/captions": [
      { offsetMs: 128000, maskedText: "면으로 만들었어요" },
    ],
    "/api/broadcasts/373/chats": [
      {
        id: 1,
        nickname: "손님",
        body: "비누 향이 궁금해요",
        offsetMs: 7000,
        clientId: null,
      },
    ],
    "/api/broadcasts/373/like": { count: 8, mine: false },
    "/api/broadcasts/373/scenes/1": {
      productId: 1,
      offsetMs: 128000,
      url: "/scene.m3u8",
    },
    "/api/broadcasts/mine": [
      { id: 373, hostId: 1, title: live.title, status: "LIVE" },
    ],
    "/api/broadcasts/373/live-metrics": {
      viewerCount: 12,
      likeCount: 8,
      orderCount: 3,
      salesAmount: 18000,
    },
    "/api/broadcasts/373/ingest": null,
  };
  type SendCount = (count: number, id?: number) => void;
  let onSubscribe: (send: SendCount) => void;
  const subscribed = new Promise<SendCount>((resolve) => {
    onSubscribe = resolve;
  });
  await page.routeWebSocket("**/ws", (socket) => {
    socket.onMessage((frame) => {
      const text = frame.toString();
      if (text.startsWith("CONNECT\n"))
        socket.send("CONNECTED\nversion:1.2\nheart-beat:0,0\n\n\0");
      if (!text.startsWith("SUBSCRIBE\n")) return;
      const receipt = text.match(/^receipt:(.+)$/m)![1];
      const subscription = text.match(/^id:(.+)$/m)![1];
      socket.send("RECEIPT\nreceipt-id:" + receipt + "\n\n\0");
      onSubscribe((count, broadcastId = 373) => {
        const body = JSON.stringify({
          type: "VIEWER_COUNT",
          broadcastId,
          data: { count },
        });
        socket.send(
          "MESSAGE\nsubscription:" +
            subscription +
            "\ndestination:/sub/broadcasts/373\nmessage-id:" +
            count +
            "\n\n" +
            body +
            "\0",
        );
      });
    });
  });
  await page.route("**/*", (route) => {
    const address = route.request().url();
    if (!address.startsWith(url)) return route.abort();
    const { pathname } = new URL(address);
    if (pathname === "/src/broadcast/ivsPlayer.ts")
      return route.fulfill({
        contentType: "application/javascript",
        body: `
      export const isPlayerSupported=true, PlayerEventType={}, PlayerState={};
      export function create(){let element;return {
        attachHTMLVideoElement(video){element=video},load(url){element.dataset.source=new URL(url).pathname},
        setMuted(){},addEventListener(){},play(){},delete(){}
      }}`,
      });
    if (!pathname.startsWith("/api/")) return route.continue();
    if (
      pathname.endsWith("/timeline/settings") &&
      route.request().method() === "POST"
    ) {
      const update = route.request().postDataJSON();
      changes.push(update);
      Object.assign(responses[pathname] as object, update);
    }
    if (
      pathname.endsWith("/timeline/key") &&
      route.request().method() !== "GET"
    )
      responses[pathname] = route.request().method() === "POST";
    if (pathname.endsWith("/scenes/1")) {
      assert.equal(new URL(address).search, `?atMs=${expectedMs}`);
      Object.assign(responses[pathname] as object, { offsetMs: expectedMs });
    }
    if (!ready && pathname.endsWith("/scenes/1"))
      return route.fulfill({
        status: 409,
        json: {
          success: false,
          data: null,
          error: { code: "SCENE_NOT_READY", message: "준비 중" },
        },
      });
    if (!(pathname in responses)) return route.abort();
    return route.fulfill({
      json: { success: true, data: responses[pathname], error: null },
    });
  });
  await page.goto(url + "broadcasts/373");
  await t.test(
    "T-461-2 현재 인원은 같은 방송의 집계가 도착한 뒤에만 보인다",
    { timeout: 15000 },
    async () => {
      const stamp = page.locator(".viewer-live");
      await stamp.waitFor();
      assert.doesNotMatch(await stamp.innerText(), /명/);
      const audience = await subscribed;
      // 소켓 구독이 영상보다 먼저 끝날 수도 있어 서버처럼 같은 인원을 다시 보낸다.
      const tick = setInterval(() => audience(0), 200);
      try {
        await stamp.getByText(/현재 시청자 0명/).waitFor();
      } finally {
        clearInterval(tick);
      }
      audience(10500);
      audience(999, 404);
      await stamp.getByText(/현재 시청자 10,500명/).waitFor();
      for (const width of [390, 1440]) {
        await page.setViewportSize({ width, height: 844 });
        const box = await stamp.boundingBox();
        assert.ok(box && box.x + box.width <= width);
      }
      await page.setViewportSize({ width: 390, height: 844 });
    },
  );
  const chat = page.getByLabel("채팅 쓰기");
  await chat.fill("성분도 알려주세요");
  await page.getByRole("tab", { name: "채팅" }).press("End");
  await page.getByRole("tab", { name: "타임라인", selected: true }).waitFor();
  const panel = page.getByRole("tabpanel", { name: "타임라인" });
  await panel.getByText(/주제별 목차/).waitFor();
  assert.equal(await panel.getByText("아직 소개 전").count(), 0);
  assert.equal(await panel.getByText("치약").count(), 0);
  const open = panel.getByRole("button", { name: "비누 상품 특징 2:08 재생" });
  const showDetails = panel.getByRole("button", { name: "비누 세부 목차" });
  const color = panel.getByRole("button", {
    name: /^비누 색상 2:25 재생( 중)?$/,
  });
  const playColor = async () => {
    assert.equal(await color.count(), 0);
    const box = await showDetails.boundingBox();
    assert.ok(box && box.width >= 44 && box.height >= 44);
    await showDetails.press("Enter");
    const collapse = panel.getByRole("button", {
      name: "비누 요약 목차",
      expanded: true,
    });
    await collapse.waitFor();
    assert.equal(
      await panel.getByRole("button", { name: /재생( 중)?$/ }).count(),
      6,
    );
    expectedMs = 145347;
    await color.click();
    await panel
      .getByRole("button", { name: "비누 색상 2:25 재생 중", exact: true })
      .waitFor();
    assert.equal(await color.getAttribute("aria-current"), "time");
    await collapse.click();
    await showDetails.waitFor();
    assert.equal(await showDetails.getAttribute("aria-expanded"), "false");
    await panel.getByText("2:25 재생 중", { exact: true }).waitFor();
    await panel
      .getByRole("button", { name: /비누 색상 2:25 재생 중 상품 정보/ })
      .waitFor();
    assert.equal(await panel.locator(".chapter-row[data-active]").count(), 1);
    assert.equal(await open.getAttribute("aria-current"), null);
    assert.ok(await open.isEnabled());
    await showDetails.click();
    assert.equal(await color.getAttribute("aria-current"), "time");
    expectedMs = 128000;
  };
  await t.test(
    "T-439-2 묶인 주제는 첫 시각에 열고 60초를 넘긴 시각은 따로 고른다",
    async () => {
      assert.deepEqual(
        await panel
          .getByRole("button", { name: /재생$/ })
          .evaluateAll((buttons) =>
            buttons.map((button) => button.getAttribute("aria-label")),
          ),
        [
          "비누 상품 특징 2:08 재생",
          "비누 구성·규격 2:14 재생",
          "비누 구성·규격 3:15 재생",
        ],
      );
      for (const name of [
        "비누 구성·규격 2:14 재생",
        "비누 구성·규격 3:15 재생",
      ]) {
        const time = panel.getByRole("button", { name, exact: true });
        const box = await time.boundingBox();
        assert.ok(box && box.height >= 44 && box.width >= 44);
      }
    },
  );
  await open.getByText("상품 특징").click();
  await panel.getByText("잠시 뒤에 볼 수 있어요").waitFor();
  await page.locator('video[data-source="/live.m3u8"]').waitFor();
  ready = true;
  await open.click();
  await page.locator('video[data-source="/scene.m3u8"]').waitFor();
  assert.equal(await page.locator(".viewer-live").count(), 0);
  assert.equal(await open.getAttribute("aria-current"), "time");
  await t.test(
    "T-439-3 라이브에서 세부 시각을 고르고 접어도 그 시각을 표시한다",
    playColor,
  );
  await page.getByRole("button", { name: /실시간 방송 상품 치약/ }).waitFor();
  await page.getByRole("tab", { name: "채팅" }).click();
  assert.equal(await chat.inputValue(), "성분도 알려주세요");
  await page.getByText("채팅은 지금 방송과 함께 이어져요.").waitFor();
  assert.equal(await chat.getAttribute("placeholder"), "지금 방송에 채팅하기");
  await page.getByRole("button", { name: "지금 방송으로" }).click();
  await page.locator('video[data-source="/live.m3u8"]').waitFor();
  await page.goto(url + "studio/373");
  await page.getByRole("group", { name: "카메라 설정" }).waitFor();
  await page.getByText("소개한 상품 2/3").waitFor();
  const next = page.getByRole("button", { name: /다음 상품/ });
  const lastMessage = page.getByText("비누 향이 궁금해요");
  for (const [width, height] of [
    [390, 844],
    [1440, 900],
  ]) {
    await page.setViewportSize({ width, height });
    await lastMessage.waitFor();
    const before = await next.boundingBox();
    assert.ok(before && before.y + before.height <= height);
    await chat.focus();
    const tip = page.getByText(/^같은 말을 되풀이/);
    await tip.waitFor();
    const [message, notice] = await Promise.all([
      lastMessage.boundingBox(),
      tip.boundingBox(),
    ]);
    assert.ok(message && notice && message.y + message.height <= notice.y + 1);
    assert.deepEqual(await next.boundingBox(), before);
    await chat.blur();
    await tip.waitFor({ state: "hidden" });
  }
  await page.setViewportSize({ width: 390, height: 844 });
  await page
    .getByRole("button", { name: "비누 다시 소개" })
    .waitFor({ state: "attached" });
  await page
    .getByRole("button", { name: "치약 설명 끝내기" })
    .waitFor({ state: "attached" });
  const toggle = page.getByRole("switch", { name: "AI 타임라인" });
  await toggle.click();
  await page.getByText(/상품은 직접 선택해 주세요/).waitFor();
  await page.getByRole("button", { name: "기록 켜기" }).click();
  await page
    .getByRole("switch", { name: "AI 타임라인", checked: true })
    .waitFor();
  assert.deepEqual(changes, [
    { enabled: true, autoSwitch: false, revision: "current" },
  ]);
  await toggle.click();
  await page
    .getByRole("switch", { name: "AI 타임라인", checked: false })
    .waitFor();
  assert.deepEqual(changes.at(-1), {
    enabled: false,
    autoSwitch: false,
    revision: "current",
  });
  Object.assign(live, {
    status: "ENDED",
    endReason: "HOST",
    playbackUrl: null,
  });
  await page.goto(url + "broadcasts/373");
  await page.getByRole("button", { name: "장면 고르기" }).waitFor();
  await page.getByRole("button", { name: "비누 설명 장면 보기" }).click();
  await page.getByRole("button", { name: /다시보는 상품 비누/ }).waitFor();
  assert.equal(
    await page.getByRole("button", { name: "구매", exact: true }).count(),
    0,
  );
  await page.getByRole("button", { name: "다시보기 닫기" }).click();
  await page.getByRole("button", { name: "장면 고르기" }).click();
  await open.click();
  await t.test(
    "T-439-3 다시보기에서도 묶인 색상 설명을 원래 시각으로 연다",
    playColor,
  );
  await page.getByRole("button", { name: "다시보기 닫기" }).click();
  responses["/api/broadcasts/mine"] = [
    { id: 373, hostId: 1, title: live.title, status: "ENDED" },
  ];
  await page.goto(url + "studio/373");
  await page.getByRole("link", { name: "다시보기 확인" }).waitFor();
  Object.assign(live, { endReason: "OPERATOR" });
  await page.goto(url + "broadcasts/373");
  await page.getByRole("tab", { name: /상품/ }).waitFor();
  assert.equal(await page.getByRole("tab", { name: "타임라인" }).count(), 0);
  await page.goto(url + "studio/373");
  await page.getByText("운영자가 방송을 끝냈어요.").waitFor();
  assert.equal(
    await page.getByRole("link", { name: "다시보기 확인" }).count(),
    0,
  );
  responses["/api/auth/me"] = { id: 2, nickname: "운영자", role: "ADMIN" };
  await page.goto(url + "admin");
  await page.getByRole("link", { name: "AI 타임라인" }).click();
  const field = page.getByLabel("새 Ollama API 키");
  await field.fill(crypto.randomUUID());
  await page.getByRole("button", { name: "키 등록" }).click();
  await page.getByText("등록됨", { exact: true }).waitFor();
  assert.equal(await field.inputValue(), "");
  page.on("dialog", (d) => d.accept());
  await field.fill(crypto.randomUUID());
  await page.getByRole("button", { name: "키 교체" }).click();
  await page.getByRole("button", { name: "키 삭제" }).click();
  await page.getByText("미등록", { exact: true }).waitFor();
  await page.getByLabel("방송 번호").fill("373");
  await page.getByLabel("조회 사유").selectOption("REPORT");
  await page.getByRole("button", { name: "자막 조회" }).click();
  await page.getByText("면으로 만들었어요").waitFor();
  await page.getByRole("button", { name: "자막 닫기" }).click();
  assert.equal(await page.getByText("면으로 만들었어요").count(), 0);
  assert.deepEqual(errors, []);
});
