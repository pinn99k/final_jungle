import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

const AI_BROADCAST = {
  id: 7,
  title: "겨울 옷",
  companyNickname: "살구",
  status: "LIVE",
  aiHosted: true,
  startedAt: new Date().toISOString(),
  endsAt: null,
  endReason: null,
  recorded: false,
  playbackUrl: null,
  notice: null,
  speechToText: false,
  current: null,
  sound: { off: false, version: 0, note: null },
  products: [],
  host: { line: null, sounds: [], replies: [] },
};

test("T-315-17 AI 방송도 소리를 켜고 보는 동안만 보는 사람으로 센다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage();
  // 시험용 브라우저는 소리를 막지 않는다. 보통 브라우저처럼 누르기 전에는 켜지지 않게 한다.
  await page.addInitScript(() => {
    let pressed = false;
    addEventListener("click", () => (pressed = true), true);
    window.AudioContext = class extends AudioContext {
      constructor() {
        super();
        void this.suspend();
      }
      resume() {
        return pressed ? super.resume() : Promise.reject(new Error("막힘"));
      }
    };
  });
  const signals: { watching: boolean; playbackId: string }[] = [];
  const url = server.resolvedUrls!.local[0];
  await page.routeWebSocket("**/ws", () => {});
  await page.route(url + "api/**", (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path === "/api/broadcasts/7/entries")
      signals.push(request.postDataJSON());
    if (path !== "/api/broadcasts/7") return route.abort();
    return route.fulfill({
      json: { success: true, data: AI_BROADCAST, error: null },
    });
  });
  await page.goto(url + "broadcasts/7");
  const open = page.getByRole("button", { name: "눌러서 방송 보기" });
  await open.waitFor();
  assert.equal(signals.length, 0, "소리가 막혀 있으면 아직 보는 것이 아니다");

  await open.click();
  await open.waitFor({ state: "detached" });
  await page.waitForTimeout(5_500);
  assert.ok(signals.length >= 2, "보는 동안 계속 알린다");
  assert.ok(signals.every(({ watching }) => watching));
  assert.equal(new Set(signals.map(({ playbackId }) => playbackId)).size, 1);

  await page.evaluate(() => dispatchEvent(new PageTransitionEvent("pagehide")));
  await page.waitForTimeout(200);
  assert.equal(signals.at(-1)?.watching, false, "나가면 바로 알린다");
});
