import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-386-4 운영자는 전체 감지를 바꾸고, 실패와 서버 비활성 상태를 구별한다", async (t) => {
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const page = await browser.newPage();
  page.setDefaultTimeout(8000);
  let role = "ADMIN";
  let enabled = true;
  let serverEnabled = true;
  let fail = false;
  let readFailure = false;
  const requests: boolean[] = [];
  await page.route("**/*", async (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(request.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (pathname === "/api/auth/me")
      return ok({ id: 1, nickname: "운영", role });
    if (pathname === "/api/admin/speech-settings") {
      if (request.method() === "POST") {
        const next = request.postDataJSON().enabled;
        requests.push(next);
        if (fail) return route.abort();
        enabled = next;
      } else if (readFailure) return route.abort();
      return ok({ enabled, serverEnabled, revision: requests.length });
    }
    if (
      [
        "/api/broadcasts",
        "/api/admin/broadcasts/ended",
        "/api/admin/broadcasts/speech-warnings",
      ].includes(pathname)
    )
      return ok([]);
    return route.abort();
  });

  const toggle = page.getByRole("switch", { name: "전체 방송 음성 욕설 감지" });
  for (const width of [390, 1440]) {
    await page.setViewportSize({ width, height: 844 });
    await page.goto(url + "admin");
    await page.getByRole("link", { name: "STT 설정" }).click();
    await toggle.waitFor();
    assert.equal(await toggle.isChecked(), enabled);
    await page.evaluate(() => document.fonts.ready);
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
    assert.ok((await toggle.boundingBox())!.height >= 44);
    if (width === 390) {
      await toggle.evaluate((button) => {
        if (!(button instanceof HTMLButtonElement))
          throw new Error("스위치가 버튼이 아님");
        button.click();
        button.click();
      });
    } else {
      await toggle.press("Space");
    }
    await page
      .getByRole("switch", { checked: width === 1440, disabled: false })
      .waitFor();
  }
  assert.deepEqual(requests, [false, true]);
  fail = true;
  await toggle.click();
  await page.getByText(/변경 결과를 확인하지 못했어요/).waitFor();
  assert.ok(await toggle.isChecked());
  serverEnabled = false;
  await page.reload();
  await page.getByText(/서버의 음성 인식이 꺼져 있어요/).waitFor();
  readFailure = true;
  await page.reload();
  const retry = page.getByRole("button", { name: "다시 불러오기" });
  await retry.waitFor();
  readFailure = false;
  await retry.click();
  await toggle.waitFor();
  role = "SHOWHOST";
  await page.reload();
  await page.getByText("운영자만 볼 수 있는 화면이에요.").waitFor();
  assert.equal(await toggle.count(), 0);
});
