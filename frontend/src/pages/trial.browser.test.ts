import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

const COMPANY = 3;

const product = (id: number, name: string) => ({
  id,
  name,
  imageUrl: `/demo/${id}.jpg`,
  price: 10_000,
});

test("T-315-32 T-315-33 T-315-34 T-315-35 시험 화면에서 켜고, 멈추고, 못 켜는 까닭을 본다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, hmr: false, watch: null },
  });
  t.after(() => server.close());
  await server.listen();
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  const url = server.resolvedUrls!.local[0];
  await page.context().addCookies([{ name: "XSRF-TOKEN", value: "t", url }]);

  const trial = (step: string, endReason: string | null = null) => ({
    id: 7,
    broadcastId: step === "LIVE" ? 31 : null,
    step,
    leftMs: step === "LIVE" ? 214_000 : null,
    endReason,
  });
  let allowed = true;
  let stoppable = true;
  let view: Record<string, unknown> = {
    blocked: null,
    spentUsd: 0.414,
    limitUsd: 3,
    fakeVoice: false,
    products: [1, 2, 3, 4].map((id) => product(id, `겨울옷 ${id}`)),
    busyMinutes: null,
    trial: null,
  };
  const asked: string[] = [];
  await page.route(url + "api/**", (route) => {
    const request = route.request();
    const { pathname: path } = new URL(request.url());
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    const fail = (status: number, code: string, message: string) =>
      route.fulfill({
        status,
        json: { success: false, data: null, error: { code, message } },
      });
    if (path === "/api/auth/me")
      return ok({ id: COMPANY, role: "COMPANY", nickname: "살구" });
    if (path.startsWith("/api/ai-trials")) {
      if (!allowed) return fail(403, "FORBIDDEN", "권한이 없습니다.");
      if (request.method() !== "GET")
        asked.push(
          `${request.method()} ${path} ${request.postData() ?? ""}`.trim(),
        );
      if (request.method() === "POST")
        view = { ...view, trial: trial("WRITING") };
      if (request.method() === "DELETE") {
        if (!stoppable)
          return fail(500, "INTERNAL_ERROR", "멈추지 못했습니다.");
        view = { ...view, trial: trial("ENDED", "STOPPED") };
      }
      return ok(view);
    }
    if (path === "/api/broadcasts/31/chats") return ok([]);
    if (path === "/api/broadcasts/31")
      return ok({
        id: 31,
        aiHosted: true,
        trial: true,
        title: "겨울옷 1",
        companyId: COMPANY,
        companyNickname: "살구",
        hostId: COMPANY,
        hostNickname: "살구",
        status: "LIVE",
        startedAt: new Date().toISOString(),
        endsAt: null,
        endReason: null,
        recorded: false,
        playbackUrl: null,
        notice: null,
        speechToText: false,
        current: null,
        sound: { off: false, version: 0, note: null },
        products: [
          {
            ...product(1, "겨울옷 1"),
            introduced: true,
            options: [{ id: 10, color: null, size: null, stock: 5 }],
          },
        ],
        host: { line: null, sounds: [], replies: [] },
      });
    return route.abort();
  });
  // 준비 중이 아닐 때는 화면이 드물게 다시 읽는다. 기다리지 않고 새로 연다.
  const reopen = (next: Record<string, unknown>) => {
    view = { ...view, ...next };
    return page.reload();
  };
  const start = page.getByRole("button", { name: "시험 시나리오 시작" });
  const fits = () =>
    page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    );
  await page.goto(url + "studio/trial");

  await page.getByText("오늘 쓴 돈 0.41달러 / 하루 3.00달러").waitFor();
  const boxes = page.getByRole("checkbox");
  assert.equal(await page.getByRole("checkbox", { checked: true }).count(), 2);
  await boxes.nth(2).check();
  assert.ok(await boxes.nth(3).isDisabled(), "세 개까지만 고른다");
  await boxes.nth(0).uncheck();
  assert.ok(await fits());
  await start.click();
  assert.deepEqual(asked, ['POST /api/ai-trials {"productIds":[2,3]}']);

  const now = page.locator('[aria-current="step"]');
  await now.filter({ hasText: "대본 쓰는 중" }).waitFor();
  view = { ...view, trial: trial("VOICING") };
  await now.filter({ hasText: "목소리 준비 중" }).waitFor();
  await page.getByRole("button", { name: "멈추기" }).click();
  await page.getByRole("status").getByText("시험을 멈췄어요.").waitFor();
  assert.equal(asked.at(-1), "DELETE /api/ai-trials/7");
  assert.ok(await start.isEnabled(), "바로 다시 켤 수 있다");

  await reopen({ trial: trial("ENDED", "SCRIPT") });
  await page.getByText("AI가 대본을 쓰지 못해 멈췄어요.").waitFor();
  for (const [blocked, why] of [
    ["MONEY", "오늘 쓸 수 있는 돈이"],
    ["KEY", "AI 키가 없어요"],
    ["ENGINE", "AI 서버가 답하지 않아요"],
  ]) {
    await reopen({ blocked });
    await page.getByRole("alert").getByText(why).waitFor();
    assert.ok(await start.isDisabled(), blocked);
  }
  await reopen({ blocked: null, busyMinutes: 4, trial: null });
  await page.getByText("늦어도 4분 뒤에 끝나요").waitFor();
  assert.ok(await start.isDisabled());

  await reopen({ busyMinutes: null, trial: trial("LIVE") });
  await page.getByRole("timer").getByText(/3:3\d/).waitFor();
  await page.getByRole("tab", { name: "테스트" }).waitFor();
  assert.equal(await page.getByRole("button", { name: /^구매/ }).count(), 0);
  assert.ok(await fits());
  stoppable = false;
  await page.getByRole("button", { name: "멈추기" }).click();
  await page.getByText("멈추지 못했습니다.").waitFor();
  stoppable = true;
  await page.getByRole("button", { name: "멈추기" }).click();
  await page.getByText("시험을 멈췄어요.").waitFor();

  allowed = false;
  await page.reload();
  await page.getByText("운영자와 시험용 기업 계정만 쓸 수 있어요.").waitFor();
  assert.equal(await start.count(), 0);
});
