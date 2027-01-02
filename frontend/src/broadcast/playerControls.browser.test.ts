import assert from "node:assert/strict";
import { test, type TestContext } from "node:test";
import { chromium, type Locator, type Page } from "playwright-core";
import { createServer } from "vite";
import { sample } from "../products/sampleModel.ts";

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
  screen: "live" | "studio" | "ended" | "ai" = "live",
  {
    waitForModel,
    switching = false,
    scheduled = false,
  }: {
    waitForModel?: Promise<void>;
    switching?: boolean;
    scheduled?: boolean;
  } = {},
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
  const errors: string[] = [];
  const modelRequests: string[] = [];
  const modelClicks: { type: string; productId: number }[] = [];
  page.on("request", (req) => {
    if (new URL(req.url()).searchParams.get("format") === "glb")
      modelRequests.push(req.url());
  });
  page.on("pageerror", (e) => errors.push(e.message));
  t.after(() => assert.deepEqual(errors, []));
  const live = {
    id: 395,
    aiHosted: screen === "ai",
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
        imageUrl:
          screen === "ai"
            ? "/api/products/images/00000000-0000-4000-8000-000000000001?model=1"
            : "/demo/soap.jpg",
        options: [{ id: 1, color: null, size: null, stock: 5 }],
      },
    ],
  };
  if (switching) {
    const first = live.products[0]!;
    live.products.push(
      {
        ...first,
        id: 2,
        name: "컵",
        introduced: false,
        imageUrl: first.imageUrl.replace("1?model", "2?model"),
      },
      {
        ...first,
        id: 3,
        name: "수건",
        introduced: false,
        imageUrl: "/demo/soap.jpg",
      },
    );
  }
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
  await page.route("**/*", async (route) => {
    const address = route.request().url();
    if (!address.startsWith(url)) return route.abort();
    const { pathname } = new URL(address);
    const script = (body: string) =>
      route.fulfill({ contentType: "application/javascript", body });
    if (pathname === "/src/broadcast/ivsPlayer.ts") return script(playback);
    if (switching && pathname === "/src/live/realtime.ts")
      return script(`
        export function openRealtime(id,{onNews,onChange}){
          const receive=event=>onNews({broadcastId:id,type:"PRODUCT_CHANGED",data:event.detail});
          const count=event=>onNews({broadcastId:id,type:"VIEWER_COUNT",data:{count:event.detail}});
          window.addEventListener("test-product",receive);
          window.addEventListener("test-count",count);
          onChange("open");
          return {send(){return true},close(){
            window.removeEventListener("test-product",receive);
            window.removeEventListener("test-count",count);
          }}
        }`);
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
    if (
      screen === "ai" &&
      live.products.some(
        ({ imageUrl }) =>
          imageUrl.endsWith("?model=1") &&
          address ===
            url +
              imageUrl
                .slice(1)
                .replace("?model=1", "?format=glb&broadcastId=395"),
      )
    ) {
      await waitForModel;
      return route.fulfill({
        contentType: "model/gltf-binary",
        body: Buffer.from(sample()),
      });
    }
    if (pathname === "/api/broadcasts/395/clicks") {
      modelClicks.push(route.request().postDataJSON());
      return route.fulfill({
        json: { success: true, data: null, error: null },
      });
    }
    if (!pathname.startsWith("/api/")) return route.continue();
    if (!(pathname in data)) return route.abort();
    return route.fulfill({
      json: { success: true, data: data[pathname], error: null },
    });
  });
  await page.goto(
    url + (screen === "studio" ? "studio/395" : "broadcasts/395"),
  );
  // 첫 접속은 Vite의 모듈 변환을 포함하므로 브라우저 기본 대기 시간을 쓴다.
  page.setDefaultTimeout(6000);
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const video = page.locator("video[data-state=playing]").first();
  if (!ended && !scheduled) await video.waitFor();
  return { page, button, video, live, timeline, modelRequests, modelClicks };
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

const present = async (video: Locator, label: string, lines: string[] = []) =>
  video.evaluate(
    async (element, { label, lines }) => {
      const player = element as HTMLVideoElement;
      // IVS에서 받아 보는 480p 프레임처럼 합성한 720p 화면을 줄여서 재생한다.
      const source = document.createElement("canvas");
      source.width = 1280;
      source.height = 720;
      const ctx = source.getContext("2d")!;
      ctx.fillStyle = "#fafafa";
      ctx.fillRect(0, 0, 1280, 720);
      ctx.fillStyle = "#c53819";
      ctx.textBaseline = "middle";
      ctx.textAlign = "center";
      ctx.font = '800 32px "SUIT Variable", sans-serif';
      await document.fonts.load(ctx.font, label);
      ctx.fillText(label, 865, 66);
      if (lines.length) {
        const h = lines.length * 48 + 22;
        ctx.fillStyle = "#2b1d17";
        ctx.fillRect(24, 704 - h, 1232, h);
        ctx.fillStyle = "white";
        ctx.font = '700 39px "SUIT Variable", sans-serif';
        lines.forEach((line, i) =>
          ctx.fillText(line, 640, 704 - h + 35 + i * 48),
        );
      }
      const frame = document.createElement("canvas");
      frame.width = 852;
      frame.height = 480;
      frame.getContext("2d")!.drawImage(source, 0, 0, 852, 480);
      (player.srcObject as MediaStream | null)
        ?.getTracks()
        .forEach((track) => track.stop());
      player.srcObject = frame.captureStream(10);
      await player.play();
    },
    { label, lines },
  );

// 캔버스의 실제 위치와 크기는 확대·축소 이동이 끝난 뒤 확인한다.
async function settled(canvas: Locator) {
  await canvas.evaluate(async (el) => {
    await new Promise<void>((resolve) =>
      requestAnimationFrame(() => requestAnimationFrame(() => resolve())),
    );
    await Promise.allSettled(
      el.getAnimations().map((animation) => animation.finished),
    );
    await new Promise<void>((resolve) =>
      requestAnimationFrame(() => resolve()),
    );
  });
}

test("T-320-4 자동 연출은 보내지 않고 직접 돌려 놓은 방향과 확대만 보낸다", async (t) => {
  const { page, video, modelClicks } = await setup(t, "ai");
  const canvas = page.locator(".stage-product canvas[data-ready=true]");
  await canvas.waitFor();
  await present(video, "3D · 측면");
  assert.deepEqual(modelClicks, []);
  const bounds = await canvas.boundingBox();
  assert.ok(bounds);
  const y = bounds.y + bounds.height / 2;
  await page.mouse.move(bounds.x + bounds.width * 0.2, y);
  await page.mouse.down();
  await page.mouse.move(bounds.x + bounds.width * 0.7, y, { steps: 5 });
  assert.deepEqual(modelClicks, []);
  const sent = () =>
    page.waitForResponse((r) => r.url().endsWith("/395/clicks"));
  await Promise.all([sent(), page.mouse.up()]);
  await Promise.all([sent(), canvas.press("+")]);
  assert.deepEqual(
    modelClicks.map(({ type, productId }) => [type, productId]),
    [
      ["MODEL_BACK", 1],
      ["MODEL_ZOOM", 1],
    ],
  );
  assert.deepEqual(Object.keys(modelClicks[0]!).sort(), [
    "clickId",
    "productId",
    "type",
    "visitorId",
  ]);
});

test("T-319-14 AI 라이브에서 터치로 상품을 돌리고 확대해도 영상과 채팅은 유지한다", async (t) => {
  const { page, button, video, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  const original = await video.elementHandle();
  const chat = page.getByLabel("채팅 쓰기");
  await chat.fill("옆모습");
  await chat.blur();
  const canvas = page.getByLabel("비누 3D 돌려 보기");
  await canvas.waitFor();
  const videoBox = await video.boundingBox();
  assert.ok(videoBox);
  await page.locator(".stage-product canvas[data-ready=true]").waitFor();
  assert.equal(modelRequests.length, 1);
  assert.equal(
    await canvas.evaluate((el) => getComputedStyle(el).opacity),
    "0",
  );
  assert.equal(await page.locator(".stage-product[data-manual]").count(), 0);
  const box = await canvas.boundingBox();
  assert.ok(box);
  assert.ok(
    Math.abs(
      box.x + box.width / 2 - videoBox.x - (videoBox.width * 865) / 1280,
    ) < 2,
  );
  assert.ok(box.y + box.height < videoBox.y + videoBox.height * 0.75);
  const session = await page.context().newCDPSession(page);
  const at = (x: number, id = 0) => ({
    x: box.x + x * box.width,
    y: box.y + box.height / 2,
    id,
  });
  const touch = (
    type: "touchStart" | "touchMove" | "touchEnd",
    ...touchPoints: ReturnType<typeof at>[]
  ) => session.send("Input.dispatchTouchEvent", { type, touchPoints });
  await present(video, "3D · 측면");
  await touch("touchStart", at(0.2));
  assert.equal(await canvas.getAttribute("data-yaw"), "90");
  assert.equal(
    await canvas.evaluate((el) => getComputedStyle(el).opacity),
    "1",
  );
  assert.equal(await page.getByText("3D 준비 중").count(), 0);
  await touch("touchMove", at(0.7));
  await touch("touchEnd");
  await page.waitForFunction(
    () =>
      Math.abs(Number(document.querySelector("canvas")?.dataset.yaw) - 210) < 1,
  );
  await page
    .locator(".stage-product[data-manual] canvas[data-ready=true]")
    .waitFor();
  await present(video, "3D · 후면");
  assert.ok(Math.abs(Number(await canvas.getAttribute("data-yaw")) - 210) < 1);
  await button("AI 설명으로").tap();
  // 버튼 탭과 다음 두 손가락 입력 사이에 직접 보기가 끝났는지 확인한다.
  await page
    .locator(".stage-product[data-manual]")
    .waitFor({ state: "detached" });
  await button("끌어 돌리기").waitFor();
  await touch("touchStart", at(0.4), at(0.6, 1));
  await page.locator(".stage-product[data-manual]").waitFor();
  assert.equal(await canvas.getAttribute("data-yaw"), "180");
  await touch("touchMove", at(0.25), at(0.75, 1));
  await touch("touchEnd");
  await page.waitForFunction(
    () => Number(document.querySelector("canvas")?.dataset.zoom) > 1.3,
  );
  assert.equal(await canvas.getAttribute("data-yaw"), "180");
  await settled(canvas);
  const enlarged = await canvas.boundingBox();
  const expandedVideo = await video.boundingBox();
  assert.ok(enlarged && expandedVideo && enlarged.height > videoBox.height);
  assert.equal(enlarged.height, 844);
  assert.deepEqual(enlarged, expandedVideo);
  assert.equal(enlarged.width, videoBox.width);
  await page.setViewportSize({ width: 844, height: 390 });
  await button("정면으로 돌아가기").tap();
  await page
    .locator(".broadcast-viewer[data-expanded]")
    .waitFor({ state: "hidden" });
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
  assert.equal(await canvas.getAttribute("data-yaw"), "0");
  await button("AI 설명으로").tap();
  assert.equal(await page.locator(".stage-product[data-manual]").count(), 0);
  await page.setViewportSize({ width: 1440, height: 900 });
  await present(video, "대표 사진");
  await button("끌어 돌리기").click();
  assert.equal(await page.locator(".stage-product[data-manual]").count(), 0);
  await present(video, "3D · 정면");
  await button("3D 다시 시도").click();
  assert.equal(await canvas.getAttribute("data-yaw"), "0");
  await button("정면으로 돌아가기").click();
  // 휴대폰이 터치 뒤의 click을 생략해도 손을 뗄 때 방송으로 돌아가야 한다.
  await button("AI 설명으로").evaluate((el) => {
    el.addEventListener("touchend", (event) => event.preventDefault(), {
      once: true,
      passive: false,
    });
  });
  await button("AI 설명으로").tap();
  await button("끌어 돌리기").waitFor();
  assert.equal(modelRequests.length, 1);
  assert.equal(await chat.inputValue(), "옆모습");
  assert.ok(
    await original.evaluate(
      (node) =>
        node.isConnected && node.getAttribute("data-state") === "playing",
    ),
  );
});

test("T-319-15 미리 받는 중에 시작한 손동작은 처음 만진 방송 각도에 이어진다", async (t) => {
  let release!: () => void;
  const pending = new Promise<void>((resolve) => {
    release = resolve;
  });
  t.after(() => release());
  const { page, video, modelRequests } = await setup(t, "ai", {
    waitForModel: pending,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await present(video, "3D · 후면");
  const canvas = page.getByLabel("비누 3D 돌려 보기");
  const box = await canvas.boundingBox();
  assert.ok(box);
  assert.equal(modelRequests.length, 1);
  assert.equal(await canvas.getAttribute("data-ready"), null);
  const session = await page.context().newCDPSession(page);
  const point = (fraction: number) => ({
    x: box.x + box.width * fraction,
    y: box.y + box.height / 2,
  });
  await session.send("Input.dispatchTouchEvent", {
    type: "touchStart",
    touchPoints: [point(0.5)],
  });
  await session.send("Input.dispatchTouchEvent", {
    type: "touchMove",
    touchPoints: [point(0.625)],
  });
  await session.send("Input.dispatchTouchEvent", {
    type: "touchEnd",
    touchPoints: [],
  });
  await page.getByText("3D 준비 중").waitFor();
  assert.equal(
    await canvas.evaluate((el) => getComputedStyle(el).opacity),
    "0",
  );
  await present(video, "3D · 정면");
  release();
  await page
    .locator(".stage-product[data-manual] canvas[data-ready=true]")
    .waitFor();
  assert.ok(Math.abs(Number(await canvas.getAttribute("data-yaw")) - 210) < 1);
  assert.equal(modelRequests.length, 1);
});

test("T-319-16 확대할 때만 같은 3D 캔버스가 방송 화면 전체를 쓴다", async (t) => {
  const { page, button, video, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  await present(video, "3D · 측면");
  const canvas = page.locator(".stage-product canvas[data-ready=true]");
  await canvas.waitFor();
  const original = await canvas.elementHandle();
  const player = page.locator(".viewer-player");
  const small = await canvas.boundingBox();
  assert.ok(small);
  const full = async () => {
    await settled(canvas);
    const area = await player.boundingBox();
    const actual = await canvas.boundingBox();
    assert.ok(area && actual);
    assert.ok(
      Math.abs(actual.y - area.y) < 1 && Math.abs(actual.x - area.x) < 1,
    );
    assert.ok(
      Math.abs(actual.height - area.height) < 1 &&
        Math.abs(actual.width - area.width) < 1,
    );
    assert.ok(await original!.evaluate((el) => el.isConnected));
  };
  await canvas.press("=");
  await full();
  assert.equal(await canvas.getAttribute("data-yaw"), "90");
  await canvas.press("ArrowRight");
  assert.equal(await canvas.getAttribute("data-yaw"), "100");
  await canvas.press("-");
  await settled(canvas);
  assert.deepEqual(await canvas.boundingBox(), small);
  assert.equal(await canvas.getAttribute("data-yaw"), "100");
  await canvas.hover();
  await page.mouse.wheel(0, -460);
  await page.waitForFunction(
    () =>
      Number(
        document.querySelector(".stage-item canvas")?.getAttribute("data-zoom"),
      ) > 1.3,
  );
  await full();
  assert.equal(await canvas.getAttribute("data-zoom"), "2");
  await button("원래 크기로").click();
  await settled(canvas);
  assert.deepEqual(await canvas.boundingBox(), small);
  assert.equal(await canvas.getAttribute("data-yaw"), "100");
  await canvas.press("=");
  await page.setViewportSize({ width: 844, height: 390 });
  await full();
  await button("AI 설명으로").tap();
  assert.equal(await page.locator(".stage-product[data-manual]").count(), 0);
  const normal = await canvas.boundingBox();
  const playerBox = await player.boundingBox();
  assert.ok(normal && playerBox && normal.height < playerBox.height * 0.6);

  await page.setViewportSize({ width: 390, height: 844 });
  await button("전체 화면").press("Enter");
  await button("전체 화면 종료").waitFor();
  await button("전체 화면 종료").focus();
  await canvas.hover();
  await page.mouse.wheel(0, -460);
  await page.locator(".stage-product[data-zoomed]").waitFor();
  await full();
  assert.equal((await canvas.boundingBox())?.height, 844);
  await page.waitForFunction(() =>
    [".player-bar", ".player-panels"].every((selector) => {
      const control = document.querySelector(selector);
      return (
        control &&
        getComputedStyle(control).opacity === "0" &&
        getComputedStyle(control).pointerEvents === "none"
      );
    }),
  );
  await button("원래 크기로").tap();
  await settled(canvas);
  await button("전체 화면 종료").press("Enter");
  await button("전체 화면").waitFor();
  assert.equal(modelRequests.length, 1);
});

async function touchZoom(page: Page, canvas: Locator) {
  const session = await page.context().newCDPSession(page);
  return async (out: boolean) => {
    const box = await canvas.boundingBox();
    assert.ok(box);
    const pair = (delta: number) =>
      [0, 1].map((id) => ({
        id,
        x: box.x + box.width * (0.5 + (id ? delta : -delta)),
        y: box.y + box.height / 2,
      }));
    await session.send("Input.dispatchTouchEvent", {
      type: "touchStart",
      touchPoints: pair(out ? 0.09 : 0.23),
    });
    await session.send("Input.dispatchTouchEvent", {
      type: "touchMove",
      touchPoints: pair(out ? 0.23 : 0.09),
    });
    await session.send("Input.dispatchTouchEvent", {
      type: "touchEnd",
      touchPoints: [],
    });
    await settled(canvas);
  };
}

test("T-319-17 휴대폰에서 두 손가락으로 켠 세로 전체 화면만 자동으로 복귀한다", async (t) => {
  const { page, video, button, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  await present(video, "3D · 측면");
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  const initial = await canvas.boundingBox();
  const node = await canvas.elementHandle();
  const full = page.locator(".broadcast-viewer[data-expanded]");
  const pinch = await touchZoom(page, canvas);
  const restored = async () => {
    await full.waitFor({ state: "hidden" });
    await page.waitForFunction(() => !document.fullscreenElement);
    assert.deepEqual(await canvas.boundingBox(), initial);
    assert.equal(await canvas.getAttribute("data-zoom"), "1");
    assert.ok(await node!.evaluate((el) => el.isConnected));
  };
  await page.evaluate(() => {
    Object.defineProperty(screen.orientation, "lock", {
      value: async (direction: string) => {
        document.body.dataset.orientation = direction;
      },
    });
  });
  await pinch(true);
  await full.waitFor();
  await page.waitForFunction(
    () =>
      document.fullscreenElement &&
      document.body.dataset.orientation === "portrait",
  );
  assert.equal(await canvas.getAttribute("data-yaw"), "90");
  await canvas.press("ArrowRight");
  await pinch(false);
  await restored();
  assert.equal(await canvas.getAttribute("data-yaw"), "100");

  await pinch(true);
  await page.waitForFunction(() => !!document.fullscreenElement);
  await page.evaluate(() => document.exitFullscreen());
  await restored();

  await page.evaluate(() => {
    Object.defineProperty(document, "fullscreenEnabled", { value: false });
  });
  await pinch(true);
  await full.waitFor();
  assert.equal((await canvas.boundingBox())?.height, 844);
  await page.keyboard.press("Escape");
  await restored();
  await pinch(true);
  await button("원래 크기로").tap();
  await restored();
  await pinch(true);
  await button("AI 설명으로").tap();
  await full.waitFor({ state: "hidden" });
  assert.equal(await canvas.getAttribute("data-zoom"), "1");

  await button("전체 화면").press("Enter");
  await full.waitFor();
  await pinch(true);
  await page.locator(".stage-product[data-zoomed]").waitFor();
  await pinch(false);
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
  assert.equal(await full.count(), 1);
  await button("전체 화면 종료").press("Enter");
  await restored();
  assert.equal(modelRequests.length, 1);
});

test("T-319-17 준비 중에 확대하고 손을 떼도 모델이 보일 때만 창을 채운다", async (t) => {
  let release!: () => void;
  const pending = new Promise<void>((resolve) => {
    release = resolve;
  });
  t.after(() => release());
  const { page, video, button, modelRequests } = await setup(t, "ai", {
    waitForModel: pending,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await present(video, "3D · 후면");
  const canvas = page.locator(".stage-item canvas");
  const full = page.locator(".broadcast-viewer[data-expanded]");
  await page.evaluate(() => {
    Object.defineProperty(Element.prototype, "requestFullscreen", {
      value: async () => {
        document.body.dataset.attempt = "yes";
        throw new Error("시험에서 전체 화면을 차단했어요.");
      },
    });
  });
  const pinch = await touchZoom(page, canvas);
  await pinch(true);
  await page.getByText("3D 준비 중").waitFor();
  assert.equal(await full.count(), 0);
  await present(video, "3D · 정면");
  release();
  await full.waitFor();
  await settled(canvas);
  assert.equal(await canvas.getAttribute("data-yaw"), "180");
  assert.equal((await canvas.boundingBox())?.height, 844);
  assert.equal(await page.locator("body").getAttribute("data-attempt"), "yes");
  await button("원래 크기로").tap();
  await full.waitFor({ state: "hidden" });
  assert.equal(await canvas.getAttribute("data-yaw"), "180");
  assert.equal(modelRequests.length, 1);
});

test("T-319-18 첫 조작 안내, 두 번 탭 이동과 세 방향 선택이 같은 모델에서 이어진다", async (t) => {
  const { page, video, button, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  await present(video, "3D · 측면");
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  await page.getByText("두 번 눌러 확대").waitFor();
  const session = await page.context().newCDPSession(page);
  const tapTwice = async () => {
    const box = await canvas.boundingBox();
    assert.ok(box);
    const pt = { x: box.x + box.width / 2, y: box.y + box.height / 2 };
    for (let i = 0; i < 2; i++) {
      await session.send("Input.dispatchTouchEvent", {
        type: "touchStart",
        touchPoints: [pt],
      });
      await session.send("Input.dispatchTouchEvent", {
        type: "touchEnd",
        touchPoints: [],
      });
    }
    await settled(canvas);
  };
  await canvas.evaluate((el) => {
    const animate = el.animate.bind(el);
    el.animate = (frames, options) => {
      const motion = animate(frames, options);
      el.dataset.motions =
        (el.dataset.motions ?? "") + motion.effect?.getTiming().direction;
      return motion;
    };
  });
  await tapTwice();
  await page.waitForFunction(() => !!document.fullscreenElement);
  assert.equal(await page.locator(".stage-hint").count(), 0);
  assert.equal(await canvas.getAttribute("data-yaw"), "90");
  assert.equal(await canvas.getAttribute("data-zoom"), "2");
  assert.equal(await canvas.getAttribute("data-motions"), "normal");
  for (const [index, label] of ["정면", "측면", "후면"].entries()) {
    await button(label).tap();
    assert.equal(await canvas.getAttribute("data-yaw"), String(index * 90));
    assert.equal(await button(label).getAttribute("aria-pressed"), "true");
    assert.equal(await canvas.getAttribute("data-zoom"), "2");
  }
  await tapTwice();
  await page.waitForFunction(() => !document.fullscreenElement);
  assert.equal(await canvas.getAttribute("data-motions"), "normalreverse");
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
  assert.equal(await canvas.getAttribute("data-yaw"), "180");
  await button("정면").tap();
  assert.equal(await canvas.getAttribute("data-yaw"), "0");
  await button("AI 설명으로").tap();
  assert.equal(await page.locator(".stage-hint").count(), 0);
  assert.equal(modelRequests.length, 1);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await present(video, "3D · 정면");
  await tapTwice();
  assert.equal(await canvas.getAttribute("data-zoom"), "2");
  assert.equal(await canvas.getAttribute("data-motions"), "normalreverse");
  await tapTwice();
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
});

test("T-319-19 빠르게 돌린 뒤 관성으로 움직이고 다시 만지면 멈춘다", async (t) => {
  const { page, video, button } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  await present(video, "3D · 정면");
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  const box = await canvas.boundingBox();
  assert.ok(box);
  const session = await page.context().newCDPSession(page);
  const gesture = (
    type: "touchStart" | "touchMove" | "touchEnd",
    fraction?: number,
  ) =>
    session.send("Input.dispatchTouchEvent", {
      type,
      touchPoints:
        fraction === undefined
          ? []
          : [{ x: box.x + box.width * fraction, y: box.y + box.height * 0.5 }],
    });
  const flick = async () => {
    await gesture("touchStart", 0.3);
    for (const f of [0.4, 0.5, 0.6]) await gesture("touchMove", f);
    await gesture("touchEnd");
  };
  const angle = async () => Number(await canvas.getAttribute("data-yaw"));
  await flick();
  await page.waitForFunction(
    () =>
      Number(
        document.querySelector(".stage-item canvas")?.getAttribute("data-yaw"),
      ) > 74,
  );
  await gesture("touchStart", 0.5);
  const at = await angle();
  assert.ok(at > 72 && at < 140);
  await page.waitForTimeout(180);
  assert.equal(await angle(), at);
  await gesture("touchEnd");
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
  await button("정면").tap();
  await flick();
  await button("후면").tap();
  await page.waitForTimeout(160);
  assert.equal(await angle(), 180);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await button("정면").tap();
  await flick();
  await page.waitForTimeout(150);
  assert.ok(Math.abs((await angle()) - 72) < 1);
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
});

test("T-319-20 확대 중 재생하는 자막이 바뀌어도 상품과 겹치지 않는다", async (t) => {
  const { page, video, button, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  await present(video, "3D · 정면", ["정면을 보여 드려요"]);
  const pinch = await touchZoom(page, canvas);
  await pinch(true);
  const caption = page.locator(".stage-caption");
  await caption.waitFor();
  const check = async () => {
    const item = await canvas.boundingBox(),
      sub = await caption.boundingBox(),
      frame = await video.boundingBox();
    assert.ok(item && sub && frame);
    assert.ok(
      item.y + item.height <= sub.y + 1 &&
        sub.y + sub.height <= frame.y + frame.height + 1,
    );
    assert.ok(item.width <= frame.width + 1 && sub.width <= frame.width);
    assert.equal(await canvas.getAttribute("data-detail"), null);
    return sub.height;
  };
  const one = await check();
  await present(video, "3D · 측면", [
    "측면도 보여 드릴게요",
    "상품을 돌려 보세요",
  ]);
  await page.waitForFunction(
    () =>
      Number(
        document.querySelector<HTMLCanvasElement>(".stage-caption")?.height,
      ) > 100,
  );
  assert.ok((await check()) > one);
  await present(video, "3D · 후면");
  await caption.waitFor({ state: "hidden" });
  assert.equal(await canvas.getAttribute("data-yaw"), "0");
  await button("AI 설명으로").tap();
  assert.equal(await caption.count(), 0);
  assert.equal(modelRequests.length, 1);
});

test("T-319-21 부분 확대를 직접 선택한 경우에만 세부를 옮기고 확대한다", async (t) => {
  const { page, video, button, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  const node = await canvas.elementHandle();
  // 한 면짜리 시험 삼각형은 정면에서 가로로 이동할 때 그림의 중심이 바뀐다.
  await present(video, "3D · 정면", ["정면을 볼게요"]);
  const pinch = await touchZoom(page, canvas);
  await pinch(true);
  await pinch(true);
  assert.equal(await canvas.getAttribute("data-detail"), null);
  assert.equal(await canvas.getAttribute("data-zoom"), "2");
  assert.ok(
    ["bright", "dark", "neutral"].includes(
      (await canvas.getAttribute("data-light"))!,
    ),
  );
  await button("부분 확대").tap();
  assert.equal(await canvas.getAttribute("data-detail"), "1.75");
  const session = await page.context().newCDPSession(page);
  const box = await canvas.boundingBox();
  assert.ok(box);
  const drag = async () => {
    for (const x of [0.4, 0.5, 0.63]) {
      await session.send("Input.dispatchTouchEvent", {
        type: x === 0.4 ? "touchStart" : "touchMove",
        touchPoints: [{ x: box.x + box.width * x, y: box.y + box.height / 2 }],
      });
    }
    await session.send("Input.dispatchTouchEvent", {
      type: "touchEnd",
      touchPoints: [],
    });
    await settled(canvas);
  };
  const center = () =>
    canvas.evaluate((el) => {
      const c = el as HTMLCanvasElement;
      const pixels = c
        .getContext("2d")!
        .getImageData(0, 0, c.width, c.height).data;
      let sum = 0,
        count = 0;
      for (let i = 3; i < pixels.length; i += 4)
        if (pixels[i]) {
          sum += Math.floor(i / 4) % c.width;
          count++;
        }
      return sum / count;
    });
  await settled(canvas);
  const start = await center();
  await drag();
  assert.ok((await center()) > start);
  // 끌기 직후 브라우저가 click을 생략해도 탭 한 번에 한 단계만 바뀐다.
  const more = button("부분 더 확대");
  await more.evaluate((el) =>
    el.addEventListener("click", (e) => e.stopPropagation(), { once: true }),
  );
  await more.tap();
  assert.equal(await canvas.getAttribute("data-detail"), "2");
  await more.tap();
  assert.equal(await canvas.getAttribute("data-detail"), "2.25");
  await more.press("Enter");
  assert.equal(await canvas.getAttribute("data-detail"), "2.5");
  assert.equal(await canvas.getAttribute("data-yaw"), "0");
  assert.equal(await canvas.getAttribute("data-pitch"), "0");
  await pinch(true);
  assert.equal(await canvas.getAttribute("data-detail"), "3");
  await button("부분 축소").tap();
  assert.equal(await canvas.getAttribute("data-detail"), "2.75");
  await button("후면").tap();
  assert.equal(await canvas.getAttribute("data-detail"), "2.75");
  await button("전체 보기").tap();
  assert.equal(await canvas.getAttribute("data-detail"), null);
  assert.equal(await canvas.getAttribute("data-yaw"), "180");
  assert.equal(await canvas.getAttribute("data-zoom"), "2");
  await button("부분 확대").tap();
  await button("원래 크기로").tap();
  await settled(canvas);
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
  assert.equal(await canvas.getAttribute("data-detail"), null);
  assert.ok(await node!.evaluate((el) => el.isConnected));
  assert.equal(modelRequests.length, 1);
});

test("T-319-23 터치 화면에서 느릴 때만 해상도를 낮추고 멈추면 원래 각도와 선명도를 복구한다", async (t) => {
  const { page, video, modelRequests } = await setup(t, "ai");
  await page.setViewportSize({ width: 390, height: 844 });
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  await present(video, "3D · 정면");
  const pinch = await touchZoom(page, canvas);
  await pinch(true);
  const session = await page.context().newCDPSession(page);
  const box = await canvas.boundingBox();
  assert.ok(box);
  await session.send("Input.dispatchTouchEvent", {
    type: "touchStart",
    touchPoints: [{ x: box.x + box.width / 2, y: box.y + box.height / 2 }],
  });
  const result = await canvas.evaluate(async (node) => {
    const el = node as HTMLCanvasElement;
    const ctx = el.getContext("2d")!;
    // 실제로 브라우저를 멈추지 않고 3D 한 프레임에만 그리기 비용을 더한다.
    const now = performance.now.bind(performance);
    const put = ctx.putImageData.bind(ctx);
    let cost = 0;
    performance.now = () => now() + cost;
    ctx.putImageData = (...args: unknown[]) => {
      Reflect.apply(put, ctx, args);
      cost += 50;
    };
    const widths = [el.width];
    const bounds = el.getBoundingClientRect();
    try {
      for (let i = 0; i < 9; i++) {
        el.dispatchEvent(
          new KeyboardEvent("keydown", { key: "ArrowRight", bubbles: true }),
        );
        await new Promise((r) =>
          requestAnimationFrame(() =>
            requestAnimationFrame(() => requestAnimationFrame(r)),
          ),
        );
        widths.push(el.width);
      }
      return {
        widths,
        yaw: el.dataset.yaw,
        stable: el.getBoundingClientRect().width === bounds.width,
      };
    } finally {
      performance.now = now;
      ctx.putImageData = put;
    }
  });
  assert(result.stable);
  assert.ok(Math.min(...result.widths) < result.widths[0]!);
  // 손을 대고 있을 때는 복원 대기 시간보다 오래 걸리는 프레임도 같은 동작에 포함한다.
  await page.waitForTimeout(420);
  assert.equal(
    await canvas.evaluate((n) => (n as HTMLCanvasElement).width),
    result.widths.at(-1),
  );
  await session.send("Input.dispatchTouchEvent", {
    type: "touchEnd",
    touchPoints: [],
  });
  await page.waitForFunction(
    (w) =>
      document.querySelector<HTMLCanvasElement>(".stage-item canvas")?.width ===
      w,
    result.widths[0],
  );
  assert.equal(await canvas.getAttribute("data-yaw"), result.yaw);
  assert.equal(await canvas.getAttribute("data-zoom"), "2");
  assert.equal(modelRequests.length, 1);
});
test("T-319-25 부분 확대 중 다른 상품으로 바뀌면 지난 모델과 배율을 지우고 영상은 유지한다", async (t) => {
  const { page, video, button, modelRequests } = await setup(t, "ai", {
    switching: true,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  const canvas = page.locator(".stage-item canvas[data-ready=true]");
  await canvas.waitFor();
  await present(video, "3D · 정면");
  const player = await video.elementHandle();
  const first = await canvas.elementHandle();
  const audience = async (count: number) => {
    await page.evaluate((detail) => {
      window.dispatchEvent(new CustomEvent("test-count", { detail }));
    }, count);
    await page
      .locator(".viewer-live")
      .getByText(`현재 시청자 ${count}명`)
      .waitFor({ state: "attached" });
  };
  await audience(7);
  const pinch = await touchZoom(page, canvas);
  await pinch(true);
  await button("부분 확대").tap();
  assert.equal(await canvas.getAttribute("data-detail"), "1.75");
  await audience(8);
  assert.equal(await canvas.getAttribute("data-detail"), "1.75");
  assert.ok(await first!.evaluate((node) => node.isConnected));
  const introduce = (eventId: number, productId: number) =>
    page.evaluate(
      ({ eventId, productId }) => {
        window.dispatchEvent(
          new CustomEvent("test-product", {
            detail: { eventId, productId, offsetMs: 5000, endedMs: null },
          }),
        );
      },
      { eventId, productId },
    );
  await page.keyboard.press("k");
  await button("재생").waitFor();
  await canvas.waitFor({ state: "hidden" });
  await introduce(3, 2);
  const cup = page.getByLabel("컵 3D 돌려 보기");
  await cup.waitFor({ state: "attached" });
  assert.equal(await cup.isVisible(), false);
  await button("재생").tap();
  await cup.waitFor();
  await canvas.waitFor();
  assert.equal(await first!.evaluate((n) => n.isConnected), false);
  assert.equal(await canvas.getAttribute("data-zoom"), "1");
  assert.equal(await canvas.getAttribute("data-detail"), null);
  await page
    .locator(".broadcast-viewer[data-expanded]")
    .waitFor({ state: "detached" });
  await audience(9);
  await page.locator(".viewer-live").getByText("현재 시청자 9명").waitFor();
  await introduce(2, 1);
  await settled(canvas);
  assert.equal(await canvas.getAttribute("aria-label"), "컵 3D 돌려 보기");
  await introduce(4, 3);
  await page.locator(".stage-product").waitFor({ state: "detached" });
  assert.equal(modelRequests.length, 2);
  assert.ok(await player!.evaluate((n) => n.isConnected));
  assert.equal(await video.getAttribute("data-state"), "playing");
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
  const { button } = await setup(t, "studio", { scheduled: true });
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
