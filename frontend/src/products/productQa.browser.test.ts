import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-374-5 상품 상세와 라이브에서 질문은 선택한 상품과 본인 화면에만 남는다", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  page.setDefaultTimeout(8000);
  await page
    .context()
    .addCookies([{ name: "XSRF-TOKEN", value: crypto.randomUUID(), url }]);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  const goods = ["무선 키보드", "무선 마우스"].map((name, index) => ({
    name,
    id: index + 1,
    companyNickname: "살구",
    price: 32000,
    imageUrl: index ? "/demo/desk-mouse.jpg" : "/demo/desk-keyboard.jpg",
    extraImageUrls: [],
    features: [{ label: "소재", value: "알루미늄" }],
    notices: [],
    description: null,
    origin: null,
    broadcasts: [],
    soldOut: false,
    material: "알루미늄",
    care: null,
    sizeGuide: null,
    introduced: true,
    options: [{ id: index + 1, color: null, size: null, stock: 5 }],
  }));
  const data: Record<string, unknown> = {
    "/api/product-qa": true,
    "/api/notifications/unread-count": { count: 0 },
    "/api/cart": { items: [] },
    "/api/auth/me": { id: 2, role: "BUYER", nickname: "시청자" },
    "/api/products/1": goods[0],
    "/api/products/2": goods[1],
    "/api/broadcasts/374": {
      id: 374,
      title: "일하는 책상",
      companyNickname: "살구",
      status: "LIVE",
      recorded: false,
      startedAt: new Date().toISOString(),
      playbackUrl: null,
      notice: null,
      current: { eventId: 1, productId: 1, offsetMs: 0, endedMs: null },
      sound: { off: false, version: 0, note: null },
      products: goods,
    },
    "/api/broadcasts/374/chats": [],
    "/api/broadcasts/374/like": { mine: false, count: 0 },
  };
  const sent: unknown[] = [];
  let failure = "";
  let changeOnReply = false;
  await page.route("**/*", (route) => {
    const req = route.request();
    if (!req.url().startsWith(url)) return route.abort();
    const { pathname } = new URL(req.url());
    if (pathname === "/src/live/realtime.ts")
      return route.fulfill({
        contentType: "application/javascript",
        body: `
      export function openRealtime(id, handlers){
        window.changeProduct=()=>handlers.onNews({type:'PRODUCT_CHANGED',data:{productId:2,eventId:2,offsetMs:1000,endedMs:null}});
        return {close(){},send(){throw new Error('공개 채팅으로 전송됨')}};
      }`,
      });
    if (!pathname.startsWith("/api/")) return route.continue();
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (pathname.endsWith("/questions")) {
      sent.push([pathname, req.method(), req.postDataJSON()]);
      if (failure)
        return route.fulfill({
          status: failure === "UNAUTHORIZED" ? 401 : 503,
          json: {
            success: false,
            error: { code: failure, message: "답을 받을 수 없어요." },
          },
        });
      if (changeOnReply)
        return route.fulfill({
          headers: {
            "Set-Cookie": `XSRF-TOKEN=${crypto.randomUUID()}; Path=/`,
          },
          json: {
            success: true,
            data: { facts: goods[0].features },
            error: null,
          },
        });
      return ok({ facts: pathname.includes("/1/") ? goods[0].features : [] });
    }
    return pathname in data ? ok(data[pathname]) : route.abort();
  });
  const dialog = page.getByRole("dialog");
  const field = dialog.getByLabel("궁금한 점");
  const send = dialog.getByRole("button", { name: "질문하기", exact: true });
  const current = page.locator(".now-selling");
  const first = page.getByRole("button", {
    name: "무선 키보드 AI에게 상품 질문하기",
  });
  await page.goto(url + "products/1");
  await first.click();
  assert.equal(await send.isDisabled(), true);
  await dialog.getByRole("button", { name: "소재" }).click();
  assert.equal(await field.inputValue(), "소재 알려주세요");
  await field.press("Enter");
  await dialog.getByText("알루미늄", { exact: true }).waitFor();
  await dialog.getByText("등록 정보 · 소재").waitFor();
  await page.keyboard.press("Escape");
  await dialog.waitFor({ state: "hidden" });
  assert.equal(
    await first.evaluate((el) => el === document.activeElement),
    true,
  );
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto(url + "broadcasts/374");
  await page.getByText(/채팅은 모두에게 보여요/).waitFor();
  assert.equal(await page.getByText("AI 답변 준비 중").count(), 0);
  await current.getByRole("button", { name: "무선 키보드 AI 질문" }).click();
  await field.fill("어떤 소재인가요?");
  await page.evaluate(() =>
    (window as Window & { changeProduct?: () => void }).changeProduct!(),
  );
  await current.getByText("무선 마우스", { exact: true }).waitFor();
  await page.setViewportSize({ width: 844, height: 390 });
  await send.click();
  const result = dialog.getByText("알루미늄", { exact: true });
  await result.waitFor();
  assert.ok(
    await result.evaluate((el) => {
      const area = el.closest("section")!.getBoundingClientRect();
      const answer = el.getBoundingClientRect();
      return area.top <= answer.top && answer.bottom <= area.bottom;
    }),
  );
  assert.deepEqual(sent, [
    ["/api/products/1/questions", "POST", { question: "소재 알려주세요" }],
    ["/api/products/1/questions", "POST", { question: "어떤 소재인가요?" }],
  ]);
  await dialog.getByRole("button", { name: "창 닫기" }).click();
  await page.setViewportSize({ width: 320, height: 680 });
  await page.getByRole("tab", { name: /상품/ }).click();
  await page
    .locator(".viewer-goods")
    .getByRole("button", { name: "무선 마우스 AI 질문" })
    .click();
  assert.equal(await field.inputValue(), "");
  await field.fill("방금 한 말이 뭐예요?");
  await send.click();
  await dialog.getByText(/확인할 수 없어요/).waitFor();
  assert.equal(await dialog.getByText("알루미늄").count(), 0);
  assert.equal(
    await dialog.evaluate((el) => el.scrollWidth <= el.clientWidth),
    true,
  );
  await dialog.getByRole("button", { name: "다른 질문하기" }).click();
  failure = "PRODUCT_QA_UNAVAILABLE";
  await field.fill("지연 시험");
  await send.click();
  await dialog.getByText("답을 받을 수 없어요.").waitFor();
  assert.equal(await field.inputValue(), "지연 시험");
  failure = "UNAUTHORIZED";
  await send.click();
  await dialog.getByText(/로그인이 만료/).waitFor();
  assert.equal(await field.count(), 0);
  assert.equal(sent.length, 5);
  data["/api/auth/me"] = null;
  await page.goto(url + "products/1");
  await first.click();
  await dialog.getByRole("link", { name: "로그인" }).waitFor();
  assert.equal(await field.count(), 0);
  assert.equal(sent.length, 5);
  data["/api/auth/me"] = { id: 2, role: "BUYER", nickname: "시청자" };
  await page.reload();
  await first.click();
  assert.equal(await field.inputValue(), "");
  assert.equal(sent.length, 5);
  failure = "";
  data["/api/auth/me"] = { id: 3, role: "BUYER", nickname: "다른 사람" };
  await field.fill("다른 계정으로 보내지 않기");
  await send.click();
  await dialog.getByText(/로그인이 만료/).waitFor();
  assert.equal(sent.length, 5);
  await page.reload();
  await first.click();
  await field.fill("소재");
  await send.click();
  await dialog.getByText("알루미늄", { exact: true }).waitFor();
  await page.evaluate(() => {
    window.dispatchEvent(
      new StorageEvent("storage", { key: "tcomuse-auth-changed" }),
    );
  });
  await dialog.getByText(/로그인이 만료/).waitFor();
  assert.equal(await dialog.getByText("알루미늄", { exact: true }).count(), 0);
  assert.equal(sent.length, 6);
  await page.reload();
  await first.click();
  changeOnReply = true;
  await field.fill("뒤늦은 답을 노출하지 않기");
  // 뒤늦게 세션 만료 안내로 바뀌더라도 그 전에 잠시 보인 답을 놓치지 않는다.
  const shown = await dialog.evaluateHandle((box) => {
    const seen: string[] = [];
    new MutationObserver((changes) => {
      for (const change of changes) {
        for (const node of change.addedNodes) {
          if (node.textContent?.includes("알루미늄")) seen.push("답 노출");
        }
      }
    }).observe(box, { childList: true, subtree: true });
    return seen;
  });
  await send.click();
  await dialog
    .getByText(/로그인이 만료|알루미늄/)
    .first()
    .waitFor();
  assert.deepEqual(await shown.jsonValue(), []);
  await dialog.getByText(/로그인이 만료/).waitFor();
  assert.equal(await dialog.getByText("알루미늄", { exact: true }).count(), 0);
  assert.equal(sent.length, 7);
  data["/api/product-qa"] = false;
  await page.reload();
  await page.getByRole("heading", { name: "무선 키보드" }).waitFor();
  assert.equal(await first.count(), 0);
  assert.deepEqual(errors, []);
});
