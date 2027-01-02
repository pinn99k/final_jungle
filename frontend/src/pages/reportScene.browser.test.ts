import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

// 녹화나 송출 없이 실제로 재생기에 전달한 위치와 재생 순서를 확인한다.
const playback = `
export const PlayerEventType={ERROR:"error", SEEK_COMPLETED:"seek", PLAYBACK_BLOCKED:"blocked"};
export const PlayerState={READY:"ready", PLAYING:"playing", ENDED:"ended"};
export const isPlayerSupported=true;
export function create(){
  const events = {};
  let video, time = 0;
  return {
    addEventListener(name, listener){events[name]=listener},
    attachHTMLVideoElement(el){video=el},
    setMuted(value){video.muted=value},
    load(url){video.dataset.source=new URL(url).pathname;events.ready()},
    seekTo(seconds){
      time=seconds;
      events.seek(0);
      video.addEventListener("arrive",()=>events.seek(seconds),{once:true});
    },
    play(){video.dataset.from=String(time);events.playing()},
    pause(){video.dataset.paused="yes"},
    delete(){document.body.dataset.disposed="yes"}
  };
}
`;

test("T-360-3 고른 방송 시각만 요청하고 보정된 위치에서 다시보기를 연다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({
    viewport: { width: 1440, height: 900 },
    hasTouch: true,
  });
  page.setDefaultTimeout(10000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const path = "/api/broadcasts/360";
  const report = {
    trend: [{ offsetMs: 63210, count: 3 }],
    peak: { offsetMs: 63210, count: 3 },
    visitorCount: 3,
    products: [],
    timeline: [],
    endReason: "HOST",
    durationMs: 180000,
    productClicks: null,
    sceneViews: null,
    chatCount: 0,
    orderCount: 0,
    salesAmount: 1000000,
    averageWatchMs: 0,
  };
  const data: Record<string, unknown> = {
    "/api/auth/me": { id: 1, nickname: "운영", role: "ADMIN" },
    [path]: {
      id: 360,
      title: "리포트에서 시각을 고르고 녹화가 끊긴 곳도 확인하는 방송",
      status: "ENDED",
      endReason: "HOST",
      products: [],
      recorded: true,
    },
    [path + "/report"]: report,
  };
  const points: number[] = [];
  let failure = "";
  await page.routeWebSocket("**/ws", () => {});
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname, searchParams } = new URL(request.url());
    if (pathname === "/src/broadcast/ivsPlayer.ts")
      return route.fulfill({
        contentType: "application/javascript",
        body: playback,
      });
    if (!pathname.startsWith("/api/")) return route.continue();
    if (request.method() !== "GET")
      errors.push(request.method() + " " + pathname);
    if (pathname === path + "/scenes/full") {
      const at = Number(searchParams.get("atMs"));
      points.push(at);
      if (failure)
        return route.fulfill({
          status: failure === "NOT_FOUND" ? 404 : 409,
          json: {
            success: false,
            data: null,
            error: { code: failure, message: "조회 실패" },
          },
        });
      const positionMs = at === 63210 ? 12210 : 0;
      return route.fulfill({
        json: {
          success: true,
          data: {
            url:
              path +
              "/scenes/full/playlist.m3u8?atMs=" +
              at +
              "&positionMs=" +
              positionMs,
            positionMs,
          },
          error: null,
        },
      });
    }
    if (!(pathname in data)) return route.abort();
    return route.fulfill({
      json: { success: true, data: data[pathname], error: null },
    });
  });
  await page.goto(url + "broadcasts/360/report", {
    waitUntil: "domcontentloaded",
    timeout: 45000,
  });
  const slider = page.getByRole("slider");
  const open = page.getByRole("button", { name: /이 시각 장면 보기/ });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const fits = () =>
    page.evaluate(() => document.documentElement.scrollWidth <= innerWidth);
  const video = page.locator("dialog video");
  await slider.waitFor({ timeout: 45000 });
  assert.equal(await fits(), true);
  await slider.hover();
  await button("5분").click();
  assert.deepEqual(points, []);
  await open.press("Enter");
  // 재생이 시작돼도 다른 시각의 이동 완료 신호만 왔으면 화면을 가린다.
  await page.locator("dialog video[data-from]").waitFor({ state: "attached" });
  assert.equal(await video.evaluate((v) => getComputedStyle(v).opacity), "0");
  await video.dispatchEvent("arrive");
  await button("소리 켜기").waitFor();
  assert.equal(await video.evaluate((v) => getComputedStyle(v).opacity), "1");
  assert.deepEqual(points, [63210]);
  assert.equal(await video.getAttribute("data-from"), "12.21");
  assert.equal(
    await video.getAttribute("data-source"),
    path + "/scenes/full/playlist.m3u8",
  );
  assert.equal(
    await video.evaluate((v) => (v as HTMLVideoElement).muted),
    true,
  );
  await button("소리 켜기").click();
  assert.equal(
    await video.evaluate((v) => (v as HTMLVideoElement).muted),
    false,
  );
  await button("일시정지").click();
  await button("재생").click();
  await page.keyboard.press("Escape");
  await page.locator("body[data-disposed=yes]").waitFor();
  assert.equal(await open.evaluate((b) => b === document.activeElement), true);
  assert.equal(await button("5분").getAttribute("aria-pressed"), "true");
  await slider.press("ArrowRight");
  failure = "NOT_FOUND";
  await open.click();
  await page.getByText(/이 시각에는 녹화가 없어요/).waitFor();
  assert.equal(points.at(-1), 64210);
  assert.equal(await video.count(), 0);
  await button("다시보기 닫기").click();
  await slider.press("End");
  await page.getByText(/방송 종료 전 시각/).waitFor();
  assert.equal(await open.count(), 0);
  await page.setViewportSize({ width: 390, height: 844 });
  await slider.tap();
  const picked = Number(await slider.inputValue());
  assert.ok(picked > 0 && picked < 180000);
  assert.equal(await fits(), true);
  failure = "SCENE_NOT_READY";
  await open.tap();
  await page.getByText(/녹화를 준비하고 있어요/).waitFor();
  assert.equal(points.at(-1), picked);
  failure = "";
  await button("다시 시도").tap();
  await button("소리 켜기").waitFor();
  assert.equal(await video.getAttribute("data-from"), "0");
  assert.equal(await fits(), true);
  await button("다시보기 닫기").tap();
  assert.equal(Number(await slider.inputValue()), picked);
  failure = "INVALID_STATE";
  await open.tap();
  await page.getByText(/이 방송은 다시보기를 볼 수 없어요/).waitFor();
  assert.equal(await video.count(), 0);
  assert.deepEqual(errors, []);
});
