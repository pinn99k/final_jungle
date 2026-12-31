import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-391-3 내 방송과 운영 화면에서 확인해야 삭제하고 실패하면 다시 시도한다", async (t) => {
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage();
  page.setDefaultTimeout(6000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  let role = "SHOWHOST";
  let requests = 0;
  const now = new Date().toISOString();
  const item = {
    id: 391,
    title: "주말 한정 데스크 세트",
    status: "ENDED",
    hostId: 1,
    startedAt: now,
    endedAt: now,
    endReason: "HOST",
    endNote: null,
    stars: null,
    replay: "DELETABLE",
  };
  await page.route("**/*", async (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(request.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    if (
      pathname === "/api/broadcasts/391/replay" &&
      request.method() === "DELETE"
    ) {
      requests++;
      if (requests === 1)
        return route.fulfill({
          status: 503,
          json: {
            success: false,
            data: null,
            error: {
              code: "INTERNAL_ERROR",
              message: "잠시 뒤 다시 시도해 주세요.",
            },
          },
        });
      item.replay = "DELETED";
      return route.fulfill({
        json: { success: true, data: null, error: null },
      });
    }
    const responses: Record<string, unknown> = {
      "/api/auth/me": {
        id: role === "SHOWHOST" ? 1 : 2,
        role,
        nickname: "담당자",
      },
      "/api/broadcasts/mine": [item],
      "/api/broadcasts": [],
      "/api/admin/broadcasts/ended": {
        recordingEnabled: true,
        broadcasts: [{ ...item, replayHidden: false }],
        nextBefore: null,
        warnings: [],
      },
      "/api/admin/speech-settings": {
        enabled: true,
        serverEnabled: true,
        revision: 0,
      },
      "/api/admin/broadcasts/speech-warnings": [],
      "/api/admin/timeline/key": false,
    };
    if (!(pathname in responses)) return route.abort();
    return route.fulfill({
      json: { success: true, data: responses[pathname], error: null },
    });
  });
  const open = page.getByRole("button", {
    name: item.title + " 다시보기 삭제",
  });
  const dialog = page.getByRole("dialog", { name: "다시보기를 삭제할까요?" });
  const confirm = dialog.getByRole("button", { name: "삭제하기" });
  const deleted = page.getByText("다시보기 삭제됨");
  for (const width of [390, 1440]) {
    const studio = width === 390;
    role = studio ? "SHOWHOST" : "ADMIN";
    item.replay = "DELETABLE";
    await page.setViewportSize({ width, height: 844 });
    await page.goto(url + (studio ? "studio" : "admin"));
    if (!studio) await page.getByRole("link", { name: "끝난 방송" }).click();
    const count = requests;
    await open.click();
    await dialog.getByText(item.title).waitFor();
    await dialog.getByRole("button", { name: "취소" }).click();
    await dialog.waitFor({ state: "hidden" });
    assert.equal(requests, count);
    await open.click();
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
    await confirm.click();
    if (studio) {
      await dialog.getByRole("alert").waitFor();
      await confirm.click();
    }
    await deleted.waitFor();
    assert.equal(requests, studio ? 2 : 3);
    await page.reload();
    await deleted.waitFor();
    assert.equal(await open.count(), 0);
  }
  role = "COMPANY";
  item.replay = "DELETABLE";
  await page.goto(url + "studio");
  await page.getByText("쇼호스트 진행", { exact: true }).waitFor();
  assert.equal(await open.count(), 0);
  assert.deepEqual(errors, []);
});
