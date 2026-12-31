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
    "/api/auth/me": { id: 1, role: "SHOWHOST", nickname: "진행자" },
    "/api/broadcasts/395": live,
    "/api/broadcasts/mine": [
      { id: 395, hostId: 1, title: live.title, status: "LIVE" },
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
  if (!ended) await video.waitFor();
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

test("T-395-2 지난 장면에서만 탐색·배속을 고르고 실시간으로 복귀한다", async (t) => {
  const { page, button, video } = await setup(t);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole("tab", { name: "타임라인" }).click();
  await button("비누 소재 0:20 재생").click();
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
  await button("비누 소재 0:20 재생").click();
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
    ["NONE", "다시 볼 수 있는 장면이 없어요."],
  ]) {
    timeline.availability = state;
    await page.reload();
    await page.getByText(notice).waitFor();
    assert.equal(await play.count(), 0);
  }
});
