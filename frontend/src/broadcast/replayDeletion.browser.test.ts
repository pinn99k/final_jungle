import assert from "node:assert/strict";
import { test, type TestContext } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

async function setup(t: TestContext) {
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
  page.setDefaultNavigationTimeout(30000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const api = {
    role: "SHOWHOST",
    requests: 0,
    reads: 0,
    failure: 0,
    hidden: false,
  };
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
      api.requests++;
      const status = api.failure;
      if (status)
        return route.fulfill({
          status,
          json: {
            success: false,
            data: null,
            error: {
              code:
                status === 401
                  ? "UNAUTHORIZED"
                  : status === 403
                    ? "FORBIDDEN"
                    : "INTERNAL_ERROR",
              message: "잠시 뒤 다시 시도해 주세요.",
            },
          },
        });
      item.replay = "DELETED";
      return route.fulfill({
        json: { success: true, data: null, error: null },
      });
    }
    if (pathname === "/api/admin/broadcasts/ended") {
      api.reads++;
      // 삭제가 거절된 뒤에는 다음 목록 응답의 도움을 받을 수 없다.
      if (api.requests && (api.failure === 401 || api.failure === 403))
        return route.abort();
    }
    const responses: Record<string, unknown> = {
      "/api/auth/me": {
        id: api.role === "SHOWHOST" ? 1 : 2,
        role: api.role,
        nickname: "담당자",
      },
      "/api/broadcasts/mine": [item],
      "/api/broadcasts": [],
      "/api/admin/broadcasts/ended": {
        pagination: { page: 1, pageSize: 20, totalCount: 1 },
        recordingEnabled: true,
        broadcasts: [{ ...item, replayHidden: api.hidden }],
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
  return { api, item, page, url, open, dialog, confirm, deleted, errors };
}

test("T-391-3 내 방송과 운영 화면에서 확인해야 삭제하고 실패하면 다시 시도한다", async (t) => {
  const { api, item, page, url, open, dialog, confirm, deleted, errors } =
    await setup(t);
  for (const width of [390, 1440]) {
    const studio = width === 390;
    api.role = studio ? "SHOWHOST" : "ADMIN";
    api.failure = 503;
    item.replay = "DELETABLE";
    await page.setViewportSize({ width, height: 844 });
    await page.goto(url + (studio ? "studio" : "admin"));
    if (!studio) await page.getByRole("link", { name: "끝난 방송" }).click();
    const count = api.requests;
    await open.click();
    await dialog.getByText(item.title).waitFor();
    await dialog.getByRole("button", { name: "취소" }).click();
    await dialog.waitFor({ state: "hidden" });
    assert.equal(api.requests, count);
    await open.click();
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
    await confirm.click();
    await dialog.getByRole("alert").waitFor();
    assert.equal(api.requests, count + 1);
    assert.ok(await confirm.isEnabled());
    api.failure = 0;
    await confirm.click();
    await deleted.waitFor();
    assert.equal(api.requests, count + 2);
    await page.reload();
    await deleted.waitFor();
    assert.equal(await open.count(), 0);
  }
  api.role = "COMPANY";
  item.replay = "DELETABLE";
  await page.goto(url + "studio");
  await page.getByText("쇼호스트 진행", { exact: true }).waitFor();
  assert.equal(await open.count(), 0);
  assert.deepEqual(errors, []);
});

for (const status of [401, 403]) {
  test(`T-420-4 비공개 다시보기 삭제가 ${status}이면 재조회 없이 종료 기록과 확인창을 숨긴다`, async (t) => {
    const { api, page, url, open, dialog, confirm, errors } = await setup(t);
    api.role = "ADMIN";
    api.hidden = true;
    api.failure = status;
    await page.goto(url + "admin?view=ended");
    const rows = page.getByRole("table", { name: "끝난 방송 목록" });
    await rows.getByText("비공개", { exact: true }).waitFor();
    await open.click();
    await dialog.waitFor();
    const reads = api.reads;
    await confirm.click();
    await page
      .getByText("로그인 정보가 바뀌었어요. 새로고침해 주세요.")
      .waitFor();
    assert.equal(api.requests, 1);
    assert.equal(api.reads, reads);
    assert.equal(await rows.count(), 0);
    assert.equal(await dialog.count(), 0);
    assert.equal(await page.locator(".ended-table, dialog[open]").count(), 0);
    assert.deepEqual(errors, []);
  });
}
