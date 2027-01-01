import assert from "node:assert/strict";
import { test, type TestContext } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

// 영상 파일이나 외부 송출 없이도 재생기에 들어간 값과 실제 화면의 조작을 함께 확인한다.
const playback = `
 export const PlayerEventType={},PlayerState={PLAYING:"play",ENDED:"end"},isPlayerSupported=true;
 export function create(){
  let video,paused=false,rate=1,position=3,quality=-1;
  const handlers={},levels=[{name:"low",height:360},{name:"high",height:720}];
  return {
    attachHTMLVideoElement(v){video=v},
    load(url){video.dataset.source=new URL(url).pathname},
    addEventListener(key,listener){handlers[key]=listener},
    play(){paused=false;handlers.play();video.dispatchEvent(new Event('playing'))},
    pause(){paused=true;video.dispatchEvent(new Event('pause'))},
    isPaused(){return paused},setMuted(value){video.muted=value},
    getDuration(){return 45},getPosition(){return position},
    seekTo(value){position=value;video.dataset.at=value},
    setVolume(value){video.volume=value},
    getPlaybackRate(){return rate},setPlaybackRate(value){video.playbackRate=rate=value},
    getQualities(){return levels},getQuality(){return levels[quality]},
    isAutoQualityMode(){return quality===-1},
    setQuality(q){quality=levels.indexOf(q);video.dataset.quality=quality},
    setAutoQualityMode(){video.dataset.quality=quality=-1},
    delete(){}
  }
 }
`;

async function setup(
  t: TestContext,
  screen: "live" | "studio" | "ended" = "live",
  scheduled = false,
) {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({
    channel: "chrome",
    args: [
      "--use-fake-device-for-media-stream",
      "--use-fake-ui-for-media-stream",
    ],
  });
  t.after(() => browser.close());
  const page = await browser.newPage({
    viewport: { width: 1440, height: 900 },
    hasTouch: true,
  });
  page.setDefaultTimeout(6000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  t.after(() => assert.deepEqual(errors, []));
  const live = {
    id: 395,
    title: "생활용품 소개",
    companyNickname: "살구",
    status: "LIVE",
    startedAt: new Date(Date.now() - 120000).toISOString(),
    endsAt: null,
    endReason: null,
    recorded: true,
    playbackUrl: "/live.m3u8",
    notice: null,
    speechToText: true,
    current: { eventId: 1, productId: 1, offsetMs: 0, endedMs: null },
    sound: { off: false, version: 0, note: null },
    products: [
      {
        id: 1,
        name: "비누",
        price: 6500,
        introduced: true,
        imageUrl: "/demo/soap.jpg",
        options: [{ id: 1, color: null, size: null, stock: 5 }],
      },
    ],
  };
  const ended = screen === "ended";
  if (scheduled)
    Object.assign(live, {
      status: "SCHEDULED",
      startedAt: null,
      current: null,
      playbackUrl: null,
    });
  const timeline = {
    availability: "READY",
    marks: [{ productId: 1, topic: "소재", offsetMs: 20000 }],
    replay: ended
      ? {
          url: "/api/broadcasts/395/scenes/full/playlist.m3u8",
          durationMs: 45000,
        }
      : null,
  };
  if (ended)
    Object.assign(live, {
      status: "ENDED",
      endReason: "HOST",
      current: null,
      playbackUrl: null,
    });
  const data: Record<string, unknown> = {
    "/api/auth/me":
      screen === "studio"
        ? { id: 1, role: "SHOWHOST", nickname: "진행자" }
        : { id: 2, role: "BUYER", nickname: "시청자" },
    "/api/broadcasts/395": live,
    "/api/broadcasts/mine": [
      { id: 395, hostId: 1, title: live.title, status: live.status },
    ],
    "/api/broadcasts/395/like": { mine: false, count: 3 },
    "/api/broadcasts/395/chats": [],
    "/api/broadcasts/395/timeline": timeline,
    "/api/broadcasts/395/scenes/1": {
      productId: 1,
      offsetMs: 20000,
      url: "/scene.m3u8",
    },
    "/api/broadcasts/395/speech-listening": { listening: true },
    "/api/broadcasts/395/speech-warnings": {
      version: 1,
      open: [
        {
          id: 7,
          kind: "PRICE",
          word: "최저가",
          reason: "확인 필요",
          advice: "가격 확인",
        },
      ],
      released: null,
    },
    "/api/broadcasts/395/timeline/settings": {
      enabled: false,
      autoSwitch: false,
      stopReason: null,
    },
    "/api/broadcasts/395/live-metrics": {
      viewerCount: 1,
      likeCount: 3,
      orderCount: 0,
      salesAmount: 0,
    },
  };
  await page.routeWebSocket("**/ws", (socket) => {
    socket.onMessage(() => {});
  });
  await page.route("**/*", (route) => {
    const address = route.request().url();
    if (!address.startsWith(url)) return route.abort();
    const { pathname } = new URL(address);
    const script = (body: string) =>
      route.fulfill({ contentType: "application/javascript", body });
    if (pathname === "/src/broadcast/ivsPlayer.ts") return script(playback);
    if (pathname === "/src/studio/useSender.ts")
      return script(`
     export function useSender({stream,silent}){
       window.outgoing=stream;document.body.dataset.silent=String(silent);
       return [{state:'none'},()=>{}]
     }`);
    if (pathname === "/src/studio/useSpeech.ts")
      return script(`
     export function useSpeech(id,stream){window.speech=stream;return [undefined,true]}
   `);
    if (!pathname.startsWith("/api/")) return route.continue();
    if (!(pathname in data)) return route.abort();
    return route.fulfill({
      json: { success: true, data: data[pathname], error: null },
    });
  });
  await page.goto(
    url + (screen === "studio" ? "studio/395" : "broadcasts/395"),
  );
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const video = page.locator("video[data-state=playing]").first();
  if (!ended && !scheduled) await video.waitFor();
  return { page, button, video, live, timeline };
}

test("T-395-1 전체 화면과 창 안의 대체 화면에서 채팅·상품과 입력을 유지한다", async (t) => {
  const { page, button, video } = await setup(t);
  const original = await video.elementHandle();
  const chat = page.getByLabel("채팅 쓰기");
  await chat.fill("색상");
  await chat.press("f");
  assert.equal(await chat.inputValue(), "색상f");
  await chat.blur();
  await page.keyboard.press("t");
  await button("기본 보기").click();
  await page.keyboard.press("f");
  await button("채팅 열기").click();
  assert.equal(await chat.inputValue(), "색상f");
  await page.getByRole("tab", { name: /상품/ }).click();
  await page.getByRole("button", { name: /비누.*상세 보기/ }).click();
  await page.getByRole("dialog").waitFor();
  await page.keyboard.press("Escape");
  await page.getByRole("dialog").waitFor({ state: "hidden" });
  await button("패널 닫기").click();
  await button("전체 화면 종료").click();
  await page.waitForFunction(() => !document.fullscreenElement);
  assert.ok(await original.evaluate((node) => node.isConnected));
  await page.evaluate(() =>
    Object.defineProperty(document, "fullscreenEnabled", { value: false }),
  );
  await page.setViewportSize({ width: 390, height: 844 });
  await button("전체 화면").tap();
  await button("화면 잠금").tap();
  await page.keyboard.press("k");
  assert.equal(await button("일시정지").count(), 0);
  await page.setViewportSize({ width: 844, height: 390 });
  assert.equal((await video.boundingBox())?.height, 390);
  await button("화면 잠금 해제").tap();
  await button("일시정지").tap();
  await button("재생").tap();
  await page.keyboard.press("Escape");
  await button("전체 화면").waitFor();
  assert.equal(await page.getByLabel("재생 위치").count(), 0);
});

test("T-395-4 전체 화면에서 결제하면 방송 밖의 결제창과 마감 안내가 보인다", async (t) => {
  const { page, button, video } = await setup(t);
  const original = await video.elementHandle();
  const id = "00000000-0000-4000-8000-000000000395";
  await page.route("**/api/orders", (route) =>
    route.fulfill({
      json: {
        success: true,
        data: {
          orderId: 1,
          totalAmount: 6500,
          orderedAt: new Date().toISOString(),
          payment: {
            id,
            orderName: "비누",
            payUntil: new Date(Date.now() + 600000).toISOString(),
          },
        },
        error: null,
      },
    }),
  );
  // 받는 곳이 있어야 결제할 수 있다.
  await page.evaluate(() => {
    document.cookie = "XSRF-TOKEN=t";
  });
  await page.route("**/api/addresses", (route) =>
    route.fulfill({
      json: {
        success: true,
        data: [
          {
            id: 5,
            recipient: "시험",
            phone: "01000000000",
            zonecode: "00000",
            address: "시험시 가짜로 1",
            detail: "",
            isDefault: true,
            version: 1,
          },
        ],
        error: null,
      },
    }),
  );
  await page.route(`**/api/payments/${id}/abandon`, (route) =>
    route.fulfill({
      json: { success: true, data: null, error: null },
    }),
  );
  // PC의 토스 창은 방송 요소 밖에 붙는다. 실제 결제 없이 같은 위치에서 취소한다.
  await page.route("**/src/payment/toss.ts*", (route) =>
    route.fulfill({
      contentType: "application/javascript",
      body: `export function openToss() {
      return new Promise((_, reject) => {
        const cancel = document.createElement("button");
        cancel.textContent = "모의 결제 취소";
        cancel.style.cssText = "position:fixed; inset:40%; z-index:9999999";
        cancel.onclick = () => { cancel.remove(); reject({code:"USER_CANCEL"}); };
        document.body.append(cancel);
      });
    }`,
    }),
  );
  await button("전체 화면").click();
  await page.waitForFunction(() => !!document.fullscreenElement);
  await button("상품 열기").click();
  await button("비누 구매").click();
  // 주문 확인 직후 0.5초 동안은 연속 클릭으로 간주한다.
  await button("6,500원 결제하기").click({ delay: 550 });
  const deadline = page.getByText(/까지 결제하지 않으면 주문이 취소돼요/);
  await deadline.waitFor();
  await page.waitForFunction(() => !document.fullscreenElement);
  assert.equal(await page.locator("[data-expanded]").count(), 0);
  await button("모의 결제 취소").click();
  await deadline.waitFor({ state: "hidden" });
  await page.getByRole("dialog").waitFor();
  assert.ok(await original.evaluate((node) => node.isConnected));
});

test("T-395-2 지난 장면에서만 탐색·배속을 고르고 실시간으로 복귀한다", async (t) => {
  const { page, button, video } = await setup(t);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole("tab", { name: "타임라인" }).click();
  await button("비누 상품 특징 0:20 재생").click();
  const seek = page.getByLabel("재생 위치");
  await seek.waitFor();
  await page.keyboard.press("ArrowLeft");
  assert.equal(await video.getAttribute("data-at"), "0");
  await page.keyboard.press("ArrowRight");
  assert.equal(await video.getAttribute("data-at"), "10");
  const surface = page.locator(".player-surface");
  await surface.tap({ position: { x: 345, y: 80 } });
  await surface.tap({ position: { x: 345, y: 80 } });
  assert.equal(await video.getAttribute("data-at"), "20");
  await button("재생 설정").click();
  await page.getByLabel("재생 속도").selectOption("1.5");
  const level = page.getByLabel("화질");
  await level.selectOption("1");
  assert.equal(await video.getAttribute("data-quality"), "1");
  await level.selectOption("-1");
  assert.equal(await video.getAttribute("data-quality"), "-1");
  await page.getByLabel("재생 음량").fill("35");
  await button("설정 닫기").click();
  assert.deepEqual(
    await video.evaluate((v) => [
      (v as HTMLVideoElement).playbackRate,
      (v as HTMLVideoElement).volume,
    ]),
    [1.5, 0.35],
  );
  await button("지금 방송으로").click();
  await page.locator('video[data-source="/live.m3u8"]').waitFor();
  assert.equal(await seek.count(), 0);
  await button("재생 설정").click();
  assert.equal(await page.getByLabel("재생 속도").count(), 0);
  assert.equal(await page.getByLabel("재생 음량").inputValue(), "35");
});

test("T-395-3 진행 화면의 마이크·좌우 반전은 자동 제재와 송출 방향을 바꾸지 않는다", async (t) => {
  const { page, button, video } = await setup(t, "studio");
  const input = () =>
    page.evaluate(() => {
      const w = window as typeof window & {
        outgoing: MediaStream;
        speech: MediaStream;
      };
      const v = document.querySelector("video")!.srcObject as MediaStream;
      return [
        w.outgoing.getAudioTracks()[0].enabled,
        w.speech.getAudioTracks()[0].enabled,
        w.outgoing.getVideoTracks()[0] === v.getVideoTracks()[0],
        document.body.dataset.silent,
      ];
    });
  await button("잘못 걸렸어요").waitFor();
  await button("전체 화면").click();
  await button("방송 끝내기").waitFor();
  await page
    .getByRole("button", {
      name: /다음 상품|소개 끝내기|다시 소개|설명 끝내기/,
    })
    .first()
    .waitFor();
  await button("방송 화면 설정").click();
  await page.getByRole("switch", { name: "미리보기 좌우 반전" }).check();
  await button("설정 닫기").click();
  assert.equal(await video.evaluate((v) => v.style.transform), "scaleX(-1)");
  await button("마이크 끄기").click();
  assert.deepEqual(await input(), [false, false, true, "true"]);
  await button("마이크 켜기").click();
  assert.deepEqual(await input(), [true, true, true, "true"]);
  await button("전체 화면 종료").click();
});

test("T-398-3 종료 표지에서 전체 재생과 상품별 장면을 선택하고 다시 닫는다", async (t) => {
  const { page, button, video, live, timeline } = await setup(t, "ended");
  const play = button("전체 다시보기");
  const chapters = button("장면 고르기");
  await page.getByText("전체 영상 0:45").waitFor();
  for (const [width, height] of [
    [1440, 900],
    [844, 390],
    [320, 568],
    [390, 844],
  ]) {
    await page.setViewportSize({ width, height });
    for (const action of [play, chapters]) {
      const rect = await action.boundingBox();
      assert.ok(
        rect &&
          rect.height >= 44 &&
          rect.x >= 0 &&
          rect.x + rect.width <= width &&
          rect.y + rect.height <= height,
      );
    }
  }
  assert.equal(await video.count(), 0);
  await play.tap();
  await page.getByLabel("재생 위치").waitFor();
  assert.equal(await video.getAttribute("data-source"), timeline.replay?.url);
  await page.keyboard.press("ArrowRight");
  assert.equal(await video.getAttribute("data-at"), "13");
  await chapters.click();
  await button("비누 상품 특징 0:20 재생").click();
  await page.locator('video[data-source="/scene.m3u8"]').waitFor();
  await button("다시보기 닫기").click();
  await play.waitFor();
  live.products = [];
  timeline.marks = [];
  await page.reload();
  await play.click();
  await video.waitFor();
  assert.equal(await chapters.count(), 0);
  assert.equal(await page.getByRole("tab", { name: "타임라인" }).count(), 0);
  await button("다시보기 닫기").click();
  await play.waitFor();
  timeline.replay = null;
  for (const [state, notice] of [
    ["PREPARING", "녹화 영상을 준비하고 있어요."],
    ["NONE", "다시보기가 없어요."],
  ]) {
    timeline.availability = state;
    await page.reload();
    await page.getByText(notice).waitFor();
    assert.equal(await play.count(), 0);
  }
});

test("T-443-1 길게 누른 동안만 배속하고 목차 이동 전 실제 위치로 돌아간다", async (t) => {
  const { page, button, video } = await setup(t, "ended");
  await button("전체 다시보기").click();
  const surface = page.locator(".player-surface");
  await surface.hover();
  await page.mouse.down();
  await page.getByText("2배속", { exact: true }).waitFor();
  assert.equal(
    await video.evaluate((v) => (v as HTMLVideoElement).playbackRate),
    2,
  );
  await page.mouse.up();
  assert.equal(
    await video.evaluate((v) => (v as HTMLVideoElement).playbackRate),
    1,
  );
  const bar = page.getByLabel("재생 위치");
  await bar.hover();
  await page.locator(".seek-preview").getByText("비누").waitFor();
  await page.keyboard.press("ArrowRight");
  await button("장면 고르기").click();
  await button("비누 상품 특징 0:20 재생").click();
  await page.getByRole("button", { name: /0:13로 돌아가기/ }).click();
  await page.locator('video[data-at="13"]').waitFor();
  assert.equal(await page.locator(".return-stamp").count(), 0);
});

test("T-445-1 진행 화면과 종료 뒤에도 같은 글은 같은 한국 시각으로 보인다", async (t) => {
  for (const screen of ["studio", "ended"] as const) {
    const { page, live } = await setup(t, screen);
    live.startedAt = "2026-12-31T14:59:55.000Z";
    await page.route("**/api/broadcasts/395/chats", (route) =>
      route.fulfill({
        json: {
          success: true,
          data: [
            {
              id: 1,
              nickname: "단골",
              body: "반가워요",
              offsetMs: 1000,
              clientId: null,
            },
            {
              id: 2,
              nickname: "단골",
              body: "자정이에요",
              offsetMs: 5000,
              clientId: null,
            },
          ],
          error: null,
        },
      }),
    );
    await page.reload();
    if (screen === "ended") {
      await page.getByRole("tab", { name: /채팅/ }).click();
    }
    await page.locator('[data-chat-id="2"] time').waitFor();
    assert.deepEqual(
      await page.locator("[data-chat-id] time").allInnerTexts(),
      ["23:59", "00:00"],
    );
  }
});

test("T-444-1 종료 표지에서 영상을 켜지 않고 소개 상품을 연다", async (t) => {
  const { page, button, video } = await setup(t, "ended");
  await page.setViewportSize({ width: 320, height: 568 });
  await button("장면 고르기").click();
  await button("상품 1개 보기").click();
  assert.equal(
    await page.getByRole("tab", { name: /상품/ }).getAttribute("aria-selected"),
    "true",
  );
  assert.equal(await video.count(), 0);
});

test("T-446-1 라이브에서 다른 사람의 이름을 눌러 답장한다", async (t) => {
  const { page, button, live } = await setup(t);
  live.startedAt = "2026-12-31T07:09:00.000Z";
  await page.route("**/api/broadcasts/395/chats", (route) =>
    route.fulfill({
      json: {
        success: true,
        data: [
          {
            id: 10,
            nickname: "단골",
            body: "@시청자 안녕",
            offsetMs: 1000,
            clientId: null,
          },
          {
            id: 12,
            nickname: "시청자",
            body: "반가워요",
            offsetMs: 135000,
            clientId: "sent",
          },
        ],
        error: null,
      },
    }),
  );
  await page.reload();
  const field = page.getByLabel("채팅 쓰기");
  await field.fill("감사합니다");
  await button("단골님에게 답장").click();
  assert.equal(await field.inputValue(), "@단골 감사합니다");
  await page.locator("[data-mentioned]").waitFor();
  await page.locator("[data-own]").getByText("나", { exact: true }).waitFor();
  assert.equal(await page.locator(".chat-mention").innerText(), "@시청자");
  const alignments = await page
    .locator("[data-chat-id]")
    .evaluateAll((rows) =>
      rows.map((row) => [
        row.querySelector(".chat-avatar")!.getBoundingClientRect().left,
        row.querySelector("p")!.getBoundingClientRect().left,
        row.querySelector("time")!.getBoundingClientRect().right,
      ]),
    );
  assert.deepEqual(alignments[0], alignments[1]);
  assert.equal(await page.locator("[data-own] time").innerText(), "16:11");
  assert.equal(
    await page.locator("[data-mentioned] time").innerText(),
    "16:09",
  );
  await field.fill("가".repeat(180));
  await page.getByText("180/200").waitFor();
});

test("T-446-1 공백이 든 이름으로 보낸 답장은 해당 시청자에게만 강조된다", async (t) => {
  const { page, button } = await setup(t);
  let nickname = "시청자";
  const chat = {
    id: 10,
    nickname: "노란 살구",
    body: "반가워요",
    offsetMs: 1000,
    clientId: null,
  };
  await page.route("**/api/auth/me", (route) =>
    route.fulfill({
      json: {
        success: true,
        data: { id: 2, role: "BUYER", nickname },
        error: null,
      },
    }),
  );
  await page.route("**/api/broadcasts/395/chats", (route) =>
    route.fulfill({
      json: { success: true, data: [chat], error: null },
    }),
  );
  await page.reload();
  const field = page.getByLabel("채팅 쓰기");
  await field.fill("안녕");
  await button("노란 살구님에게 답장").click();
  chat.body = await field.inputValue();
  assert.equal(chat.body, '@"노란 살구" 안녕');
  chat.nickname = "작성자";
  nickname = "노란 살구";
  await page.reload();
  assert.equal(await page.locator(".chat-mention").innerText(), '@"노란 살구"');
  nickname = "노란";
  await page.reload();
  await button("작성자님에게 답장").waitFor();
  assert.equal(await page.locator("[data-mentioned]").count(), 0);
  assert.equal(await page.locator(".chat-mention").count(), 0);
});

test("T-453-1 방송 시작 전에는 진행자가 공유할 수 없다", async (t) => {
  const { button } = await setup(t, "studio", true);
  await button("방송 화면 설정").click();
  assert.ok(await button("방송 공유").isDisabled());
  assert.match(await button("방송 공유").innerText(), /방송 시작 후/);
});

test("T-453-1 방송 탭에 제목이 보이고 진행·시청 화면은 같은 공개 주소만 공유한다", async (t) => {
  for (const studio of [false, true]) {
    const { page, button, live } = await setup(
      t,
      studio ? "studio" : undefined,
    );
    await page.evaluate(() => {
      Object.defineProperty(navigator, "share", {
        configurable: true,
        value: ({ url }: { url: string }) => {
          document.body.dataset.shared = url;
          return Promise.resolve();
        },
      });
    });
    await button(studio ? "방송 화면 설정" : "재생 설정").click();
    assert.equal(
      await page.title(),
      studio ? "방송 진행 | SALGU" : "🔴 LIVE · " + live.title + " | SALGU",
    );
    await button("방송 공유").click();
    assert.equal(
      await page.locator("body").getAttribute("data-shared"),
      new URL("/api/broadcasts/395/share", page.url()).href,
    );
  }
});
