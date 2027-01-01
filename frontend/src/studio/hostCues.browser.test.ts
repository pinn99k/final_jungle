import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-450-1 시작 전에 취소할 수 있고 방송 중에는 상품 시간과 종료 요약이 보인다", async (t) => {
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
  await page
    .context()
    .addCookies([{ name: "XSRF-TOKEN", value: "test-session", url }]);
  page.setDefaultTimeout(12000);
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.name));
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  const path = "/api/broadcasts/401";

  const calls: string[] = [];
  let startedAt: string | null = null;
  const title = "봄옷 라이브";
  const products = ["자켓", "바지"].map((name, i) => ({
    id: i + 1,
    name,
    price: 34000,
    imageUrl: "/demo/knit.svg",
    introduced: i === 0,
    options: [],
  }));
  await page.route("**/*", async (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(request.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    const endpoint = pathname.replace(path, "");
    if (request.method() === "POST") {
      calls.push(endpoint);
      if (endpoint === "/start")
        startedAt = new Date(Date.now() - 45000).toISOString();
    }
    const status = startedAt ? "LIVE" : "SCHEDULED";
    const answers: Record<string, unknown> = {
      "/api/notifications/unread-count": { count: 0 },
      "/api/auth/me": { id: 17, nickname: "우리 가게", role: "COMPANY" },
      "/api/broadcasts/mine": [{ id: 401, title, status, hostId: 17 }],
      "": {
        id: 401,
        title,
        status,
        products,
        current: startedAt
          ? { productId: 1, eventId: 42, offsetMs: 15000, endedMs: null }
          : null,
        companyNickname: "봄",
        startedAt,
        endsAt: null,
        endReason: null,
        playbackUrl: null,
        recorded: false,
        speechToText: false,
        sound: { off: false, version: 0, note: null },
        notice: null,
      },
      "/start": { status, startedAt },
      "/timeline/settings": {
        enabled: false,
        autoSwitch: false,
        revision: "one",
        speechAvailable: false,
        stopReason: null,
        topics: [],
      },
      "/timeline/marks": { marks: [], introductions: [] },
      "/chats": [],
      "/live-metrics": {
        viewerCount: 9,
        likeCount: 5,
        orderCount: 3,
        salesAmount: 102000,
      },
      "/speech-listening": {
        listening: false,
        speechToText: false,
        revision: 1,
      },
      "/speech-warnings": { version: 0, open: [], released: null },
      "/like": { count: 5, mine: false },
    };
    return route.fulfill({
      json: { success: true, data: answers[endpoint] ?? null, error: null },
    });
  });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const startCalls = () =>
    calls.filter((v) => v === "/ingest" || v === "/start");
  await page.goto(url + "studio/401");
  await button("방송 켜기").click();
  await button("시작 취소").click();
  await page.waitForTimeout(3100);
  assert.deepEqual(startCalls(), []);
  await button("방송 켜기").click();
  await page.waitForTimeout(1100);
  assert.ok(await button("시작 취소").isVisible());
  assert.deepEqual(startCalls(), []);
  await button("방송 끝내기").waitFor();
  assert.deepEqual(startCalls(), ["/ingest", "/start"]);
  const stage = page.locator(".stage-next");
  await stage.getByText("1/2").waitFor();
  assert.equal(await stage.locator("button img").count(), 1);
  assert.match(
    await page.getByRole("timer", { name: "상품 설명 시간" }).innerText(),
    /^0:3\d$/,
  );
  await button("마이크 끄기").click();
  const mute = page.getByRole("timer", { name: "음소거 시간" });
  await mute.waitFor();
  await page.waitForTimeout(1150);
  assert.notEqual(await mute.innerText(), "0:00");
  await button("마이크 켜기").click();
  assert.equal(await mute.count(), 0);
  await button("방송 끝내기").click();
  const dialog = page.getByRole("dialog");
  await dialog.getByText("102,000원").waitFor();
  assert.ok(await dialog.getByText("3건").isVisible());
  assert.match(await dialog.innerText(), /0:[45]\d/);
  await button("계속 방송하기").click();
  assert.ok(!calls.includes("/end"));
  await t.test(
    "T-451-1 저장한 문구만 다시 쓰고 탭에서 로그인이 바뀌면 문구를 비운다",
    async () => {
      const editor = page.getByRole("textbox", { name: "공지 쓰기" });
      await editor.fill("배송은 내일 시작해요");
      await button("자주 쓰는 공지").click();
      const draft = page.getByRole("textbox", { name: "저장할 문구" });
      await button("문구 저장").click();
      await button("배송은 내일 시작해요 수정").click();
      await draft.fill("오늘 출발해요");
      await button("수정 저장").click();
      await button("오늘 출발해요").click();
      assert.equal(await editor.inputValue(), "오늘 출발해요");
      assert.ok(!calls.includes("/notice"));
      await page.reload();
      await button("자주 쓰는 공지").click();
      await button("오늘 출발해요 삭제").click();
      await page.getByText("저장한 문구가 없어요.").waitFor();
      await draft.fill("같은 탭 문구");
      await button("문구 저장").click();
      await button("같은 탭 문구").click();
      await button("자주 쓰는 공지").click();
      await page.evaluate(() =>
        window.dispatchEvent(
          new StorageEvent("storage", { key: "tcomuse-auth-changed" }),
        ),
      );
      await dialog.waitFor({ state: "hidden" });
      assert.equal(await editor.inputValue(), "");
      assert.equal(
        await page.evaluate(() => sessionStorage.getItem("salgu.tab-memory")),
        null,
      );
    },
  );
  assert.deepEqual(errors, []);
});
