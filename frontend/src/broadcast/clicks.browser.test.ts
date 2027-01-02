import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { type Browser, chromium, type Page } from "playwright-core";
import { createServer, type ViteDevServer } from "vite";
import type { Broadcast, Click } from "../api/broadcasts";

// 지금 방송은 곧바로 재생하고, 지난 장면은 시험이 시킬 때만 재생기의 소식을 낸다.
const player = `
 export const isPlayerSupported=true, PlayerState={PLAYING:"playing",ENDED:"ended"},
  PlayerEventType={ERROR:"error",PLAYBACK_BLOCKED:"blocked",AUDIO_BLOCKED:"audio"};
 export function create(){
  let video, source, paused=false; const on={};
  return {
   attachHTMLVideoElement(v){video=v},
   addEventListener(name,listener){on[name]=listener},
   load(url){source=new URL(url).pathname;video.dataset.source=source;(window.players??=[]).push({source,on})},
   play(){paused=false;if(source==="/live.m3u8")setTimeout(()=>on.playing(),0)},
   pause(){paused=true;video.dispatchEvent(new Event("pause"))},
   isPaused(){return paused},setMuted(){},setVolume(){},seekTo(){},
   getDuration(){return 45},getPosition(){return 3},
   getPlaybackRate(){return 1},setPlaybackRate(){},
   getQualities(){return []},getQuality(){},isAutoQualityMode(){return true},
   setQuality(){},setAutoQualityMode(){},delete(){}
  }
 }
`;

function broadcast(): Broadcast {
  return {
    id: 278,
    aiHosted: false,
    trial: false,
    title: "생활용품 소개",
    companyNickname: "살구 상점",
    status: "LIVE",
    startedAt: new Date(Date.now() - 600_000).toISOString(),
    endsAt: null,
    endReason: null,
    playbackUrl: "/live.m3u8",
    host: null,
    recorded: true,
    speechToText: true,
    sound: { off: false, version: 0, note: null },
    notice: null,
    current: { productId: 2, eventId: 2, offsetMs: 200_000, endedMs: null },
    products: ["비누", "치약", "수건"].map((name, index) => ({
      id: index + 1,
      name,
      imageUrl: "/demo/soap.jpg",
      price: 6000 + index * 1000,
      material: null,
      care: null,
      sizeGuide: null,
      introduced: index < 2,
      options: [{ id: index + 1, color: null, size: null, stock: 5 }],
    })),
  };
}

let server: ViteDevServer;
let browser: Browser;
let url: string;

before(async () => {
  server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  await server.listen();
  url = server.resolvedUrls!.local[0];
  browser = await chromium.launch({ channel: "chrome" });
});
after(async () => {
  await browser?.close();
  await server?.close();
});

/** 가짜 재생기가 남기는 것. */
type Players = {
  players?: { source: string; on: Record<string, (event: object) => void> }[];
};

type Reply = "ok" | "lost" | "hang" | { status: number; code?: string };

async function setup(t: TestContext, change: Partial<Broadcast> = {}) {
  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
  });
  t.after(() => context.close());
  const show = { ...broadcast(), ...change };
  const clicks: Click[] = [];
  const replies: Reply[] = [];
  const state = {
    sceneReady: true,
    reply: "ok" as Reply,
    /** 있으면 방송 읽기에 답하지 않고 여기에 붙잡아 둔다. */
    held: undefined as (() => Promise<void>)[] | undefined,
  };
  const errors: string[] = [];
  const warnings: string[] = [];
  const sockets: ((type: string, data: object) => void)[] = [];
  let drop = async () => {};
  // keepalive는 요청을 가로채서는 알 수 없어 보내는 자리에서 적는다.
  await context.addInitScript(() => {
    const original = window.fetch;
    window.fetch = (input, init) => {
      if (String(input).endsWith("/clicks") && !init?.keepalive)
        console.warn("keepalive 없이 보냄");
      return original(input, init);
    };
  });
  await context.addCookies([{ name: "XSRF-TOKEN", value: "test", url }]);
  const responses: Record<string, unknown> = {
    "/api/auth/me": { id: 2, role: "BUYER", nickname: "손님" },
    "/api/addresses": [],
    "/api/broadcasts/278": show,
    "/api/broadcasts/278/like": { mine: false, count: 0 },
    "/api/broadcasts/278/chats": [],
    "/api/broadcasts/278/entries": null,
    "/api/broadcasts/278/timeline": {
      availability: "READY",
      marks: [
        { productId: 1, topic: "상품 소개", offsetMs: 20_000 },
        { productId: 2, topic: "상품 소개", offsetMs: 200_000 },
      ],
      replay: { url: "/full.m3u8", durationMs: 600_000 },
    },
    "/api/broadcasts/278/scenes/1": {
      productId: 1,
      offsetMs: 20_000,
      url: "/scene1.m3u8",
    },
    "/api/broadcasts/278/scenes/2": {
      productId: 2,
      offsetMs: 200_000,
      url: "/scene2.m3u8",
    },
  };
  await context.routeWebSocket("**/ws", (socket) => {
    let subscription = "";
    drop = () => socket.close();
    socket.onMessage((message) => {
      const frame = String(message);
      if (frame.startsWith("CONNECT"))
        socket.send("CONNECTED\nversion:1.2\n\n\0");
      if (!frame.startsWith("SUBSCRIBE")) return;
      subscription = /\nid:(.+)/.exec(frame)![1];
      socket.send(
        `RECEIPT\nreceipt-id:${/\nreceipt:(.+)/.exec(frame)![1]}\n\n\0`,
      );
      sockets.push((type, data) =>
        socket.send(
          `MESSAGE\nsubscription:${subscription}\nmessage-id:${type}\ndestination:/sub/broadcasts/278\n\n${JSON.stringify({ type, broadcastId: 278, data })}\0`,
        ),
      );
    });
  });
  await context.route("**/*", (route) => {
    const address = route.request().url();
    if (!address.startsWith(url)) return route.abort();
    const { pathname } = new URL(address);
    if (pathname === "/src/broadcast/ivsPlayer.ts")
      return route.fulfill({
        contentType: "application/javascript",
        body: player,
      });
    if (!pathname.startsWith("/api/")) return route.continue();
    if (pathname.endsWith("/clicks")) {
      clicks.push(route.request().postDataJSON());
      const reply = replies.shift() ?? state.reply;
      // 답하지 않고 둔다.
      if (reply === "hang") return;
      if (reply === "lost") return route.abort();
      if (reply === "ok")
        return route.fulfill({
          json: { success: true, data: null, error: null },
        });
      return route.fulfill(
        reply.code
          ? {
              status: reply.status,
              json: {
                success: false,
                data: null,
                error: { code: reply.code, message: "실패" },
              },
            }
          : { status: reply.status, body: "<html>Bad Gateway</html>" },
      );
    }
    if (!state.sceneReady && pathname.includes("/scenes/"))
      return route.fulfill({
        status: 409,
        json: {
          success: false,
          data: null,
          error: { code: "SCENE_NOT_READY", message: "준비 중" },
        },
      });
    if (!(pathname in responses)) return route.abort();
    const answer = () =>
      route.fulfill({
        json: { success: true, data: responses[pathname], error: null },
      });
    if (state.held && pathname === "/api/broadcasts/278") {
      state.held.push(answer);
      return;
    }
    return answer();
  });
  const open = async () => {
    const page = await context.newPage();
    page.setDefaultTimeout(6000);
    page.on("pageerror", (e) => errors.push(e.message));
    page.on("console", (m) => {
      if (m.type() === "warning") warnings.push(m.text());
    });
    await page.goto(url + "broadcasts/278");
    await page.getByRole("tab", { name: /상품/ }).waitFor();
    return page;
  };
  t.after(() => {
    assert.deepEqual(errors, []);
    assert.ok(!warnings.includes("keepalive 없이 보냄"));
  });
  const page = await open();
  const button = (name: string | RegExp) =>
    page.getByRole("button", { name, exact: typeof name === "string" });
  const products = () => page.getByRole("tab", { name: /상품/ }).click();
  const summary = (name: string) =>
    page.getByRole("listitem").filter({ hasText: name }).locator("summary");
  return {
    page,
    open,
    button,
    products,
    summary,
    show,
    clicks,
    replies,
    state,
    warnings,
    responses,
    news: (type: string, data: object) =>
      sockets.forEach((send) => send(type, data)),
    listening: () => until(() => sockets.length > 0),
    /** 방송 화면을 나갔다가 같은 창에서 돌아온다. 돌아온 화면의 읽기는 release까지 답이 없다. */
    returnHeld: async (whileAway: () => void = () => {}) => {
      await until(() => sockets.length > 0);
      // 화면을 새로 열지 않고 옮겨 가야 읽어 둔 LIVE 답이 남는다.
      await page.evaluate(() => {
        history.pushState({}, "", "/terms");
        dispatchEvent(new PopStateEvent("popstate"));
      });
      await page
        .getByRole("tab", { name: /상품/ })
        .waitFor({ state: "detached" });
      whileAway();
      const held: (() => Promise<void>)[] = [];
      state.held = held;
      const before = sockets.length;
      await page.goBack();
      await until(() => sockets.length > before && held.length > 0);
      return async () => {
        state.held = undefined;
        // 듣기를 시작하며 버린 앞 요청에는 답이 닿지 않아도 된다.
        await Promise.all(held.map((answer) => answer().catch(() => {})));
      };
    },
    /** 연결이 끊긴 사이에 방송이 끝난다. 종료 소식 없이, 다시 이어진 화면이 읽어서 안다. */
    endWhileDisconnected: async () => {
      Object.assign(show, {
        status: "ENDED",
        endReason: "HOST",
        playbackUrl: null,
      });
      responses["/api/broadcasts/278"] = show;
      await drop();
      await page
        .getByRole("button", { name: "전체 다시보기", exact: true })
        .waitFor();
    },
  };
}

async function until(done: () => boolean, timeout = 8000) {
  const end = Date.now() + timeout;
  while (!done()) {
    assert.ok(Date.now() < end, "기다린 일이 일어나지 않았다");
    await new Promise((resolve) => setTimeout(resolve, 25));
  }
}

const rest = (ms = 300) => new Promise((resolve) => setTimeout(resolve, ms));

/** 기대한 만큼 오고 더는 오지 않는다. */
async function sent(clicks: Click[], expected: [Click["type"], number][]) {
  await until(() => clicks.length >= expected.length);
  await rest();
  assert.deepEqual(
    clicks.map(({ type, productId }) => [type, productId]),
    expected,
  );
}

/** 이 주소를 트는 가장 새 재생기가 소식을 낸다. */
async function fire(page: Page, source: string, name = "playing") {
  await page.waitForFunction(
    (source) =>
      (window as Players).players?.some((p) => p.source === source) &&
      document.querySelector(`video[data-source="${source}"]`),
    source,
  );
  await page.evaluate(
    ([source, name]) =>
      (window as Players)
        .players!.findLast((p) => p.source === source)!
        .on[name]({}),
    [source, name],
  );
}

const closeSheet = async (page: Page) => {
  await page.keyboard.press("Escape");
  await page.locator("dialog[open]").waitFor({ state: "detached" });
};

const P = "PRODUCT_CLICKED";
const S = "SCENE_VIEWED";
const UUID = /^[0-9a-f-]{36}$/;

test("T-278-11 상품 정보 창을 여는 곳과 구매를 누를 때마다 새 번호로 하나씩 보낸다", async (t) => {
  const { page, button, products, clicks } = await setup(t);
  await button(/^지금 소개 중 치약.*상품 정보$/).click();
  await sent(clicks, [[P, 2]]);
  // 창 안의 '상품 N개'와 닫기는 세지 않는다.
  await page
    .locator("dialog[open]")
    .getByRole("button", { name: /상품\s*3개/ })
    .click();
  await products();
  await button(/^비누.*상세 보기$/).click();
  await sent(clicks, [
    [P, 2],
    [P, 1],
  ]);
  await button("비누 6,000원 구매하기").click();
  await page.getByRole("dialog").waitFor();
  await closeSheet(page);
  await button("치약 구매").first().click();
  await closeSheet(page);
  await button("수건 구매").click();
  await closeSheet(page);
  await button("비누 장바구니 담기").click();
  await page.getByRole("tab", { name: "타임라인" }).click();
  await page
    .getByRole("tabpanel", { name: "타임라인" })
    .getByRole("button", { name: /비누.*상품 정보/ })
    .click();
  await closeSheet(page);
  await sent(clicks, [
    [P, 2],
    [P, 1],
    [P, 1],
    [P, 2],
    [P, 3],
    [P, 1],
  ]);
  assert.equal(new Set(clicks.map((c) => c.clickId)).size, clicks.length);
  for (const click of clicks) {
    assert.deepEqual(Object.keys(click).sort(), [
      "clickId",
      "productId",
      "type",
      "visitorId",
    ]);
    assert.match(click.clickId, UUID);
  }
  // 시청 구간과 같은 번호다.
  const visitor = await page.evaluate(() =>
    localStorage.getItem("broadcast-visitor:278"),
  );
  assert.deepEqual([...new Set(clicks.map((c) => c.visitorId))], [visitor]);
});

test("T-278-12 표지의 '상품 보기'와 '다른 상품' 줄도 센다", async (t) => {
  const { page, button, clicks } = await setup(t, { playbackUrl: null });
  await button("치약 사진과 상품 정보 보기").click();
  await closeSheet(page);
  await button("수건 상품 정보 보기").click();
  await closeSheet(page);
  await button("다른 상품").click();
  await sent(clicks, [
    [P, 2],
    [P, 3],
  ]);
});

test("T-278-6 '상품 정보'는 직접 펼친 것만 보내고 접거나 저절로 펼쳐진 것은 보내지 않는다", async (t) => {
  const { page, products, summary, clicks, news, listening, open } =
    await setup(t);
  await listening();
  await products();
  const facts = (name: string) =>
    page.getByRole("listitem").filter({ hasText: name }).locator("details");
  assert.equal(await facts("치약").getAttribute("open"), "");
  await sent(clicks, []);
  await summary("비누").click();
  await summary("비누").click();
  await sent(clicks, [[P, 1]]);
  await summary("비누").press("Enter");
  await summary("비누").press("Enter");
  await summary("비누").press("Space");
  await summary("비누").press("Space");
  await summary("치약").click();
  await sent(clicks, [
    [P, 1],
    [P, 1],
    [P, 1],
  ]);
  await summary("치약").click();
  const other = await open();
  await other.getByRole("tab", { name: /상품/ }).click();
  await rest();
  news("PRODUCT_CHANGED", {
    productId: 3,
    eventId: 3,
    offsetMs: 300_000,
    endedMs: null,
  });
  for (const tab of [page, other])
    await tab
      .getByRole("listitem")
      .filter({ hasText: "수건" })
      .locator("details[open]")
      .waitFor();
  await sent(clicks, [
    [P, 1],
    [P, 1],
    [P, 1],
    [P, 2],
  ]);
});

test("T-278-13 같은 방송의 두 탭은 같은 번호로 누름을 각각 보낸다", async (t) => {
  const { button, clicks, open } = await setup(t);
  await button("치약 구매").click();
  const other = await open();
  await other.getByRole("button", { name: "치약 구매", exact: true }).click();
  await sent(clicks, [
    [P, 2],
    [P, 2],
  ]);
  assert.equal(clicks[0].visitorId, clicks[1].visitorId);
  assert.notEqual(clicks[0].clickId, clicks[1].clickId);
});

test("T-278-14 답을 모르는 주문의 '주문 확인'과 저절로 열린 구매 창은 보내지 않는다", async (t) => {
  for (const buyerId of [2, null]) {
    const { page, button, clicks } = await setup(t);
    await page.evaluate((buyerId) => {
      sessionStorage.setItem(
        "orderAttempts",
        JSON.stringify([
          {
            requestId: crypto.randomUUID(),
            broadcastId: 278,
            productId: 2,
            optionId: 2,
            price: 7000,
            buyerId,
          },
        ]),
      );
    }, buyerId);
    await page.reload();
    await page.locator("dialog[open]").waitFor();
    await closeSheet(page);
    if (buyerId !== null) {
      await button("치약 주문 확인").click();
      await page.locator("dialog[open]").waitFor();
    }
    await sent(clicks, []);
  }
});

test("T-278-15 지난 장면은 실제로 재생되기 시작할 때 한 번만 보낸다", async (t) => {
  const { page, button, products, clicks, state } = await setup(t);
  await products();
  const first = button("비누 설명 장면 보기");
  const back = button("지금 방송으로");
  state.sceneReady = false;
  await first.click();
  await page.getByText("잠시 뒤에 볼 수 있어요").waitFor();
  state.sceneReady = true;
  // 재생되기 전에 닫는다.
  await first.click();
  await page.locator('video[data-source="/scene1.m3u8"]').waitFor();
  await back.click();
  // 자동 재생이 막혀 있는 동안은 세지 않는다.
  await first.click();
  await fire(page, "/scene1.m3u8", "blocked");
  await button("영상 보기").waitFor();
  await sent(clicks, []);
  await fire(page, "/scene1.m3u8");
  await sent(clicks, [[S, 1]]);
  // 버퍼링 뒤 이어짐, 멈췄다 재생, 오류 뒤 다시 틀기.
  await fire(page, "/scene1.m3u8");
  await button("일시정지").dispatchEvent("click");
  await button("재생").dispatchEvent("click");
  await fire(page, "/scene1.m3u8", "error");
  await page.locator('video[data-state="waiting"]').waitFor();
  await rest(5_200);
  await fire(page, "/scene1.m3u8");
  await sent(clicks, [[S, 1]]);
  // 다른 장면을 열었다가 되돌아간다.
  await button("치약 설명 장면 보기").click();
  await fire(page, "/scene2.m3u8");
  await button(/로 돌아가기$/).dispatchEvent("click");
  await page.locator('video[data-source="/scene1.m3u8"]').waitFor();
  await fire(page, "/scene1.m3u8");
  await sent(clicks, [
    [S, 1],
    [S, 2],
  ]);
  // 닫고 다시 누르면 새로 센다.
  await back.click();
  await first.click();
  await fire(page, "/scene1.m3u8");
  await sent(clicks, [
    [S, 1],
    [S, 2],
    [S, 1],
  ]);
  assert.equal(new Set(clicks.map((c) => c.clickId)).size, 3);
});

test("T-278-16 이미 끝났거나 시작 전인 방송에서는 보내지 않는다", async (t) => {
  await t.test("끝난 방송", async (t) => {
    const { page, button, products, summary, clicks } = await setup(t, {
      status: "ENDED",
      endReason: "HOST",
      playbackUrl: null,
    });
    await products();
    await summary("비누").click();
    await button(/^비누.*상세 보기$/).click();
    await closeSheet(page);
    await button("비누 설명 장면 보기").click();
    await fire(page, "/scene1.m3u8");
    await page.locator("video[data-state=playing]").waitFor();
    await sent(clicks, []);
  });
  await t.test("시작 전인 방송", async (t) => {
    const { page, button, products, summary, clicks } = await setup(t, {
      status: "SCHEDULED",
      startedAt: null,
      playbackUrl: null,
      current: null,
    });
    await products();
    await summary("비누").click();
    await button(/^비누.*상세 보기$/).click();
    await closeSheet(page);
    await sent(clicks, []);
  });
  await t.test(
    "방송 중에 봤다가 나가고 끝난 뒤 다시 들어온 방송",
    async (t) => {
      const { page, button, products, summary, show, clicks, returnHeld } =
        await setup(t);
      const release = await returnHeld(() =>
        Object.assign(show, {
          status: "ENDED",
          endReason: "HOST",
          playbackUrl: null,
        }),
      );
      // 답이 오기 전에는 읽어 둔 답으로 방송 중처럼 보인다.
      await button("치약 구매").first().waitFor();
      await products();
      await summary("비누").click();
      await button(/^비누.*상세 보기$/).click();
      await closeSheet(page);
      await button("비누 설명 장면 보기").click();
      await fire(page, "/scene1.m3u8");
      await page.locator("video[data-state=playing]").waitFor();
      await sent(clicks, []);
      await release();
      await button("전체 다시보기").waitFor();
      await button(/^비누.*상세 보기$/).click();
      await closeSheet(page);
      await sent(clicks, []);
    },
  );
});

test("T-278-16 나갔다 돌아와도 방송 중이면 다시 읽은 답이 온 뒤의 누름은 보낸다", async (t) => {
  const { page, button, products, show, clicks, returnHeld } = await setup(t);
  const release = await returnHeld(() =>
    Object.assign(show, { title: "다시 읽은 방송" }),
  );
  await release();
  await page.getByRole("heading", { name: "다시 읽은 방송" }).waitFor();
  await products();
  await button(/^비누.*상세 보기$/).click();
  await closeSheet(page);
  await sent(clicks, [[P, 1]]);
});

test("T-278-17 다시 읽은 답보다 종료 소식이 먼저 와도 보낸다", async (t) => {
  const { page, button, products, clicks, news, returnHeld } = await setup(t);
  const release = await returnHeld();
  news("BROADCAST_ENDED", { endReason: "HOST" });
  await button("전체 다시보기").waitFor();
  await products();
  await button(/^비누.*상세 보기$/).click();
  await closeSheet(page);
  await sent(clicks, [[P, 1]]);
  await release();
});

test("T-278-17 보던 중에 끝난 방송의 누름과 장면 보기는 보내고 전체 다시보기는 보내지 않는다", async (t) => {
  const { page, button, products, clicks, news, listening } = await setup(t);
  await listening();
  news("BROADCAST_ENDED", { endReason: "HOST" });
  await button("전체 다시보기").click();
  await fire(page, "/full.m3u8");
  await page.locator("video[data-state=playing]").waitFor();
  await sent(clicks, []);
  await button("다시보기 닫기").click();
  await products();
  await button(/^비누.*상세 보기$/).click();
  await closeSheet(page);
  await button("비누 설명 장면 보기").click();
  await fire(page, "/scene1.m3u8");
  await sent(clicks, [
    [P, 1],
    [S, 1],
  ]);
});

test("T-278-18 답이 없거나 5xx면 같은 번호로 두 번까지 다시 보내고 4xx는 다시 보내지 않는다", async (t) => {
  const { button, clicks, replies, state, warnings, page } = await setup(t);
  const buy = async () => {
    await button("치약 구매").click();
    await closeSheet(page);
  };
  replies.push("lost", { status: 503, code: "CLICK_UNAVAILABLE" });
  await buy();
  await until(() => clicks.length === 3);
  replies.push({ status: 502 });
  await buy();
  await until(() => clicks.length === 5);
  state.reply = { status: 500, code: "INTERNAL_ERROR" };
  await buy();
  await until(() => clicks.length === 8);
  await rest(3_500);
  assert.equal(clicks.length, 8);
  for (const status of [400, 404, 409]) {
    state.reply = { status, code: "INVALID_STATE" };
    await buy();
  }
  await until(() => clicks.length === 11);
  await rest(1_500);
  assert.equal(clicks.length, 11);
  const ids = clicks.map((c) => c.clickId);
  const counts = [...new Set(ids)].map(
    (id) => ids.filter((each) => each === id).length,
  );
  assert.deepEqual(counts, [3, 2, 3, 1, 1, 1]);
  // 끝내 남기지 못한 것만 알리고, 번호는 적지 않는다.
  const failed = warnings.filter((w) => w.startsWith("누름을 남기지"));
  assert.equal(failed.length, 4);
  for (const warning of warnings)
    assert.doesNotMatch(warning, /[0-9a-f]{8}-[0-9a-f]{4}/);
});

test("T-278-19 보내지 못하거나 답이 늦어도 상품 창과 장면, 구매가 그대로 열린다", async (t) => {
  const { page, button, products, clicks, state, replies } = await setup(t);
  replies.push("hang");
  state.reply = "lost";
  await products();
  await button(/^비누.*상세 보기$/).click();
  await button("비누 6,000원 구매하기").click();
  await page.getByRole("dialog").waitFor();
  await closeSheet(page);
  await button("비누 설명 장면 보기").click();
  await fire(page, "/scene1.m3u8");
  await page.locator("video[data-state=playing]").waitFor();
  await until(() => clicks.length === 7);
  assert.equal(await page.getByRole("alert").count(), 0);
});

test("T-278-20 저장소가 막히면 보내지 않고 누른 일은 그대로 된다", async (t) => {
  const { page, button, products, summary, clicks, warnings } = await setup(t);
  await page.addInitScript(() => {
    for (const method of ["getItem", "setItem"] as const) {
      const original = Storage.prototype[method] as (
        ...args: string[]
      ) => string | null;
      Storage.prototype[method] = function (this: Storage, ...args: string[]) {
        if (args[0].startsWith("broadcast-visitor")) throw new Error("막힘");
        return original.apply(this, args);
      };
    }
  });
  await page.reload();
  await products();
  await summary("비누").click();
  await button("비누 구매").click();
  await page.getByRole("dialog").waitFor();
  await closeSheet(page);
  await sent(clicks, []);
  assert.ok(warnings.some((w) => w.startsWith("브라우저 번호를 만들지 못해")));
});

test("T-278-17 끊긴 사이에 끝나 종료 소식을 놓쳐도 보던 사람의 것은 보낸다", async (t) => {
  for (const scheduled of [false, true]) {
    await t.test(
      scheduled ? "시작 전에 들어온 사람" : "방송 중에 들어온 사람",
      async (t) => {
        const {
          page,
          button,
          products,
          clicks,
          news,
          listening,
          responses,
          endWhileDisconnected,
        } = await setup(
          t,
          scheduled
            ? {
                status: "SCHEDULED",
                startedAt: null,
                playbackUrl: null,
                current: null,
              }
            : {},
        );
        await listening();
        if (scheduled) {
          // 시작한 뒤의 읽기가 실패해 소식만으로 방송 중이 된다.
          delete responses["/api/broadcasts/278"];
          news("BROADCAST_STARTED", {
            startedAt: new Date().toISOString(),
            playbackUrl: "/live.m3u8",
          });
        }
        await page.locator("video[data-state=playing]").waitFor();
        await endWhileDisconnected();
        await products();
        // 종료 소식을 놓쳐도 살 수 있다(#480).
        assert.equal(await button("비누 구매").count(), 1);
        await button(/^비누.*상세 보기$/).click();
        await closeSheet(page);
        await button("비누 설명 장면 보기").click();
        await fire(page, "/scene1.m3u8");
        await sent(clicks, [
          [P, 1],
          [S, 1],
        ]);
      },
    );
  }
});

/** 상품 목록의 비누에 구매와 장바구니 담기가, 상품 상세에 구매가 있어야 하는 만큼 있다. */
async function buyable(
  { page, button, products }: Awaited<ReturnType<typeof setup>>,
  expected: 0 | 1,
) {
  await products();
  assert.equal(await button("비누 구매").count(), expected);
  assert.equal(await button("비누 장바구니 담기").count(), expected);
  await button(/^비누.*상세 보기$/).click();
  await page.locator("dialog[open]").waitFor();
  assert.equal(await button("비누 6,000원 구매하기").count(), expected);
  await closeSheet(page);
}

test("T-480-1 끊긴 사이에 끝나 종료 소식을 놓쳐도 보던 사람은 구매 창을 연다", async (t) => {
  const screen = await setup(t);
  const { page, button, listening, endWhileDisconnected } = screen;
  await listening();
  await page.locator("video[data-state=playing]").waitFor();
  await endWhileDisconnected();
  await buyable(screen, 1);
  assert.ok(await button("비누 장바구니 담기").isEnabled());
  await button("비누 구매").click();
  await page.getByRole("dialog", { name: "이 상품을 주문할까요?" }).waitFor();
  await closeSheet(page);
  await button(/^비누.*상세 보기$/).click();
  await button("비누 6,000원 구매하기").click();
  await page.getByRole("dialog", { name: "이 상품을 주문할까요?" }).waitFor();
});

test("T-480-2 끝난 뒤에 새로 열거나 돌아온 사람에게는 구매 버튼이 없다", async (t) => {
  const ended = {
    status: "ENDED",
    endReason: "HOST",
    playbackUrl: null,
  } as const;
  await t.test("끝난 방송을 새로 연 사람", async (t) => {
    await buyable(await setup(t, ended), 0);
  });
  await t.test("방송 중에 봤다가 나가고 끝난 뒤 돌아온 사람", async (t) => {
    const screen = await setup(t);
    const { button, show, returnHeld } = screen;
    const release = await returnHeld(() => Object.assign(show, ended));
    // 답이 오기 전에는 읽어 둔 답으로 방송 중처럼 보인다.
    await button("치약 구매").first().waitFor();
    await release();
    await button("전체 다시보기").waitFor();
    await buyable(screen, 0);
  });
});

/** 받는 곳이 있는 소비자와 두 색으로 파는 비누. 주문을 보내면 answer로 답하고 보낸 것을 orders에 적는다. */
async function ordering(t: TestContext, answer: object) {
  const products = broadcast().products;
  products[0].options = ["흰색", "검정"].map((color, index) => ({
    id: 11 + index,
    color,
    size: null,
    stock: 5,
  }));
  const screen = await setup(t, { products });
  screen.responses["/api/addresses"] = [
    {
      id: 1,
      version: 1,
      recipient: "시험 손님",
      phone: "01000000000",
      zonecode: "00000",
      address: "가짜시 시험로 1",
      detail: "",
      isDefault: true,
    },
  ];
  const orders: unknown[] = [];
  await screen.page.route("**/api/orders", (route) => {
    orders.push(route.request().postDataJSON());
    return route.fulfill(answer);
  });
  /** 색을 고르고 받는 곳이 보일 때까지. */
  const pick = async () => {
    const sheet = screen.page.locator("dialog[open]");
    await sheet.getByText("검정", { exact: true }).click();
    await sheet.getByText("가짜시 시험로 1").waitFor();
    return sheet;
  };
  const pay = async () => {
    // 창이 바뀐 직후의 누름은 두 번 누른 것으로 보고 버린다.
    await rest(700);
    await screen.button("6,000원 결제하기").click();
    await until(() => orders.length === 1);
    assert.deepEqual(orders[0], {
      items: [{ optionId: 12, broadcastId: 278, quantity: 1, unitPrice: 6000 }],
      delivery: { addressId: 1, version: 1 },
    });
  };
  return { ...screen, pick, pay };
}

test("T-480-3 구매 창을 연 채 종료 소식을 놓쳐도 고르던 것이 남고 주문을 보낸다", async (t) => {
  const { button, products, listening, endWhileDisconnected, pick, pay } =
    await ordering(t, {
      json: {
        success: true,
        data: {
          orderId: 1,
          totalAmount: 6000,
          orderedAt: new Date().toISOString(),
          payment: null,
        },
        error: null,
      },
    });
  await listening();
  await products();
  await button("비누 구매").click();
  const sheet = await pick();
  await endWhileDisconnected();
  assert.ok(await sheet.getByRole("radio", { name: "검정" }).isChecked());
  await sheet.getByText("가짜시 시험로 1").waitFor();
  await pay();
  await sheet.getByRole("heading", { name: "결제했어요" }).waitFor();
});

test("T-480-4 종료 소식을 놓친 사람의 늦은 주문을 서버가 거절하면 까닭이 보인다", async (t) => {
  const { button, products, listening, endWhileDisconnected, pick, pay } =
    await ordering(t, {
      status: 409,
      json: {
        success: false,
        data: null,
        error: { code: "INVALID_STATE", message: "끝난 방송" },
      },
    });
  await listening();
  await endWhileDisconnected();
  await products();
  await button("비누 구매").click();
  const sheet = await pick();
  await pay();
  await sheet
    .getByRole("heading", { name: "이 방송에서는 이제 살 수 없어요" })
    .waitFor();
  await sheet
    .getByText("주문하지 않았어요. 방송이 끝나고 5분까지만 주문을 받아요.")
    .waitFor();
});
