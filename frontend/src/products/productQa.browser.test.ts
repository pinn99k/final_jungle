import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-374-5, T-374-7, T-374-8, T-374-9, T-494-2 상품 상세와 라이브에서 선택한 상품과 본인 화면에만 남고 직접 보낸 문의만 이관한다", async (t) => {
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
    options: [
      { id: index + 1, color: index ? "화이트" : null, size: null, stock: 5 },
    ],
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
  const transfers: { path: string; body: Record<string, unknown> }[] = [];
  let failure = "";
  let changeOnReply = false;
  let capabilityFailure = false;
  const official = {
    id: 11,
    question: "선물 포장도 가능한가요?",
    answer: "선물 포장이 가능합니다.",
    revision: 1,
    updatedAt: "2027-01-01T16:00:00Z",
  };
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
    if (pathname.endsWith("/inquiries")) {
      if (req.method() === "POST") {
        transfers.push({ path: pathname, body: req.postDataJSON() });
        return ok({ id: 91 });
      }
      return ok({ items: [], nextCursor: null });
    }
    if (pathname === "/api/product-qa" && capabilityFailure)
      return route.fulfill({
        status: 503,
        json: {
          success: false,
          error: { code: "INTERNAL_ERROR", message: "일시적인 오류" },
        },
      });
    if (pathname.endsWith("/qas"))
      return ok(pathname.includes("/1/") ? [official] : []);
    if (pathname.endsWith("/questions")) {
      sent.push([pathname, req.method(), req.postDataJSON()]);
      if (req.postDataJSON().question === "선물 포장도 가능한가요?")
        return ok({
          facts: [
            {
              label: "선물 포장 안내",
              value: "선물 포장이 가능합니다.",
              verifiedAt: "2027-01-01T16:00:00Z",
            },
          ],
        });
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
  const transfer = dialog.getByRole("button", {
    name: "판매자에게 문의하기",
    exact: true,
  });
  const compose = page.getByRole("dialog", {
    name: "판매자에게 문의하기",
    exact: true,
  });
  const inquiry = compose.getByLabel("문의 내용", { exact: true });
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
  assert.equal(transfers.length, 0);
  await transfer.click();
  await compose.getByText("무선 키보드", { exact: true }).waitFor();
  assert.equal(await inquiry.inputValue(), "어떤 소재인가요?");
  assert.ok(
    await compose
      .getByRole("radio", { name: "비공개", exact: true })
      .isChecked(),
  );
  await compose
    .getByText("공개", { exact: true })
    .filter({ has: page.locator("input") })
    .click();
  await compose.getByText(/방송 채팅에 공개/).waitFor();
  await page.keyboard.press("Escape");
  await compose.waitFor({ state: "detached" });
  assert.equal(transfers.length, 0);
  await result.waitFor();
  await transfer.click();
  await inquiry.fill("키보드 밑면도 같은 소재인가요?");
  await compose.getByRole("button", { name: "비공개로 보내기" }).click();
  await compose.getByText(/비공개 문의를 보냈어요/).waitFor();
  assert.equal(transfers.length, 1);
  assert.deepEqual(transfers[0], {
    path: "/api/products/1/inquiries",
    body: {
      requestId: transfers[0].body.requestId,
      question: "키보드 밑면도 같은 소재인가요?",
      optionId: null,
      isPublic: false,
    },
  });
  await compose.getByRole("button", { name: "닫기", exact: true }).click();
  await dialog.getByText(/판매자에게 문의를 보냈어요/).waitFor();
  assert.equal(await transfer.count(), 0);
  await dialog.getByRole("button", { name: "창 닫기" }).click();
  await page.setViewportSize({ width: 320, height: 680 });
  await page.getByRole("tab", { name: /상품/ }).click();
  await page
    .locator(".viewer-goods")
    .getByRole("button", { name: "무선 마우스 AI 질문" })
    .click();
  assert.equal(await field.inputValue(), "");
  await page.setViewportSize({ width: 320, height: 568 });
  await field.fill("방금 한 말이 뭐예요?");
  await send.click();
  await dialog.getByText(/확인할 수 없어요/).waitFor();
  const withinPanel = (el: Element) => {
    const rect = el.getBoundingClientRect();
    const area = el.closest(".sheet-scroll")!.getBoundingClientRect();
    return rect.top >= area.top && rect.bottom <= area.bottom;
  };
  assert.ok(await transfer.evaluate(withinPanel));
  await transfer.click();
  await compose.getByText("무선 마우스", { exact: true }).waitFor();
  await compose.getByLabel("상품 옵션").waitFor();
  assert.ok(
    await compose
      .getByRole("radio", { name: "비공개", exact: true })
      .evaluate(withinPanel),
  );
  assert.equal(await inquiry.inputValue(), "방금 한 말이 뭐예요?");
  await page.keyboard.press("Escape");
  await compose.waitFor({ state: "detached" });
  assert.equal(transfers.length, 1);
  assert.equal(await dialog.getByText("알루미늄").count(), 0);
  assert.equal(
    await dialog.evaluate((el) => el.scrollWidth <= el.clientWidth),
    true,
  );
  await dialog.getByRole("button", { name: "다른 질문하기" }).click();
  await dialog.getByRole("button", { name: "방금 질문 고치기" }).click();
  assert.equal(await field.inputValue(), "방금 한 말이 뭐예요?");
  assert.ok(await field.evaluate((el) => document.activeElement === el));
  failure = "PRODUCT_QA_UNAVAILABLE";
  await field.fill("지연 시험");
  await send.click();
  await dialog.getByText("답을 받을 수 없어요.").waitFor();
  assert.equal(await field.inputValue(), "지연 시험");
  await transfer.click();
  assert.equal(await inquiry.inputValue(), "지연 시험");
  await page.keyboard.press("Escape");
  await compose.waitFor({ state: "detached" });
  assert.equal(transfers.length, 1);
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
  assert.equal(await transfer.count(), 0);
  changeOnReply = false;
  await page.reload();
  await first.click();
  await dialog
    .getByRole("button", { name: official.question, exact: true })
    .click();
  assert.equal(await field.inputValue(), official.question);
  assert.equal(sent.length, 7);
  await send.click();
  await dialog.getByText("판매자가 확인한 Q&A · 2027년 1월 2일").waitFor();
  await dialog.getByText("선물 포장이 가능합니다.").waitFor();
  assert.equal(transfers.length, 1);
  // T-494-2 같은 창에서 답을 비교하되 새 질문만 AI와 판매자에게 보낸다.
  assert.equal(await field.inputValue(), "");
  failure = "PRODUCT_QA_UNAVAILABLE";
  await field.fill("재질이 뭔가요?");
  await send.click();
  await dialog.getByText("답을 받을 수 없어요.").waitFor();
  assert.equal(await field.inputValue(), "재질이 뭔가요?");
  await field.fill("소재 알려주세요");
  assert.ok(await field.evaluate((el) => document.activeElement === el));
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.setViewportSize({ width: 320, height: 568 });
  failure = "";
  await field.press("Enter");
  await dialog.getByText("알루미늄", { exact: true }).waitFor();
  assert.equal(await dialog.getByText("선물 포장이 가능합니다.").count(), 1);
  assert.ok(
    await dialog.evaluate((el) => {
      const panel = el.getBoundingClientRect();
      return (
        el.querySelector("h2")!.getBoundingClientRect().top >= panel.top &&
        el.querySelector("textarea")!.getBoundingClientRect().bottom <=
          panel.bottom
      );
    }),
  );
  assert.deepEqual(sent.at(-1), [
    "/api/products/1/questions",
    "POST",
    { question: "소재 알려주세요" },
  ]);
  assert.ok(await dialog.evaluate((el) => el.scrollWidth <= el.clientWidth));
  await transfer.click();
  assert.equal(await inquiry.inputValue(), "소재 알려주세요");
  await page.keyboard.press("Escape");
  await compose.waitFor({ state: "detached" });
  await page.keyboard.press("Escape");
  await dialog.waitFor({ state: "detached" });
  await first.click();
  await field.waitFor();
  assert.equal(await dialog.getByText("선물 포장이 가능합니다.").count(), 0);
  assert.equal(await dialog.getByText("알루미늄", { exact: true }).count(), 0);
  assert.equal(transfers.length, 1);
  // 명시적으로 공개하는 경우에만 라이브 질문으로 전송한다.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(url + "broadcasts/374");
  await page.getByRole("tab", { name: /상품/ }).click();
  await page
    .locator(".viewer-goods")
    .getByRole("button", { name: "무선 마우스 AI 질문" })
    .click();
  await field.fill("마우스는 충전식인가요?");
  await send.click();
  await dialog.getByText(/확인할 수 없어요/).waitFor();
  await transfer.click();
  assert.ok(
    await compose
      .getByRole("radio", { name: "비공개", exact: true })
      .isChecked(),
  );
  await compose
    .getByText("공개", { exact: true })
    .filter({ has: page.locator("input") })
    .click();
  await compose.getByText(/방송 채팅에 공개/).waitFor();
  await compose
    .getByRole("button", { name: "공개로 보내기", exact: true })
    .click();
  await compose.getByText(/공개 문의를 보냈어요/).waitFor();
  assert.equal(transfers.length, 2);
  assert.deepEqual(transfers[1], {
    path: "/api/products/2/inquiries",
    body: {
      requestId: transfers[1].body.requestId,
      question: "마우스는 충전식인가요?",
      optionId: null,
      isPublic: true,
      broadcastId: 374,
    },
  });
  capabilityFailure = true;
  await page.goto(url + "products/1");
  const retry = page.getByRole("button", { name: "AI 질문 다시 불러오기" });
  await retry.waitFor();
  assert.equal(await first.count(), 0);
  capabilityFailure = false;
  await retry.click();
  await first.waitFor();
  data["/api/product-qa"] = false;
  await page.goto(url + "products/1");
  await page.getByRole("heading", { name: "무선 키보드" }).waitFor();
  assert.equal(await first.count(), 0);
  // AI 요청이 공개 채팅을 쓰지 않았음을 확인한 뒤에만 채팅 전송을 허용한다.
  await page.route("**/src/live/realtime.ts*", (route) =>
    route.fulfill({
      contentType: "application/javascript",
      body: `
      export function openRealtime(id,handlers){
        window.posted=[];
        window.emit=handlers.onNews;
        window.listen=handlers.onListening;
        return {close(){},send(path,msg){
          window.posted.push({path,...msg});
          queueMicrotask(()=>handlers.onNews({type:"CHAT_ACCEPTED",data:{
            clientId:msg.clientId,chat:{id:window.posted.length,nickname:"시청자",offsetMs:1000,...msg}
          }}));
          return true;
        }};
      }`,
    }),
  );
  type Room = typeof window & {
    posted: Record<string, unknown>[];
    emit: (event: unknown) => void;
    listen: () => void;
  };
  const check = page.getByRole("checkbox", { name: "질문하기" });
  const select = page.getByLabel("질문할 상품");
  const input = page.getByLabel("채팅 쓰기");
  const log = page.getByRole("log", { name: "채팅 목록" });
  const post = page.getByRole("button", { name: "보내기", exact: true });
  for (const width of [390, 1440]) {
    await page.setViewportSize({ width, height: width === 390 ? 844 : 900 });
    await page.goto(url + "broadcasts/374");
    await check.check();
    assert.equal(await select.inputValue(), "1");
    await input.fill("충전식인가요?");
    await page.evaluate(() =>
      (window as Room).emit({
        type: "PRODUCT_CHANGED",
        data: { productId: 2, eventId: 2, offsetMs: 2000, endedMs: null },
      }),
    );
    await current.getByText("무선 마우스", { exact: true }).waitFor();
    assert.equal(await select.inputValue(), "1");
    await select.selectOption("2");
    await post.click();
    await log.getByText("질문 · 무선 마우스").waitFor();
    assert.equal(await check.isChecked(), false);
    await input.fill("반갑습니다");
    await post.click();
    await log.getByText("반갑습니다").waitFor();
    const messages = await page.evaluate(() => (window as Room).posted);
    assert.deepEqual(messages, [
      {
        path: "chat",
        clientId: messages[0].clientId,
        body: "충전식인가요?",
        question: true,
        questionProductId: 2,
      },
      { path: "chat", clientId: messages[1].clientId, body: "반갑습니다" },
    ]);
    await page.evaluate(() => {
      const event = {
        type: "LIVE_QUESTION_ANSWERED",
        data: {
          id: 9,
          productId: 2,
          question: "충전식인가요?",
          answer: "건전지 한 개로 작동해요.",
          afterChatId: 2,
        },
      };
      (window as Room).emit(event);
      (window as Room).emit(event);
    });
    await log.getByText("건전지 한 개로 작동해요.").waitFor();
    assert.equal(await log.getByText(/판매자 답변 · 무선 마우스/).count(), 1);
    await check.check();
    assert.equal(await select.inputValue(), "2");
    await page.evaluate(() =>
      (window as Room).emit({
        type: "LIVE_QUESTION_ANSWERED",
        data: {
          id: 8,
          productId: 1,
          afterChatId: 1,
          question: "보증 기간은요?",
          answer: "구매일부터 1년입니다.",
        },
      }),
    );
    await log.getByText("구매일부터 1년입니다.").waitFor();
    assert.deepEqual(
      await log
        .locator("li")
        .evaluateAll((items) =>
          items.map((item) => item.getAttribute("data-chat-id")),
        ),
      ["1", "answer-8", "2", "answer-9"],
    );
    assert.ok(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    );
  }
  data["/api/broadcasts/374"] = {
    ...(data["/api/broadcasts/374"] as object),
    current: null,
  };
  await page.reload();
  await check.check();
  await input.fill("어떤 색이 있나요?");
  assert.equal(await select.inputValue(), "0");
  assert.ok(await post.isDisabled());
  await select.selectOption("1");
  assert.ok(await post.isEnabled());
  // 재연결 사이 상품이 전부 내려가도 질문을 일반 글로 바꾸는 것은 작성자가 정한다.
  data["/api/broadcasts/374"] = {
    ...(data["/api/broadcasts/374"] as object),
    products: [],
  };
  await page.evaluate(() => (window as Room).listen());
  await select
    .locator("option")
    .filter({ hasText: "질문 가능한 상품이 없어요" })
    .waitFor({ state: "attached" });
  assert.equal(await select.inputValue(), "0");
  assert.ok(await post.isDisabled());
  assert.equal(await input.inputValue(), "어떤 색이 있나요?");
  await check.click();
  await check.waitFor({ state: "detached" });
  assert.ok(await post.isEnabled());
  await post.click();
  await log.getByText("어떤 색이 있나요?").waitFor();
  const ordinary = await page.evaluate(() => (window as Room).posted[0]);
  assert.deepEqual(ordinary, {
    path: "chat",
    clientId: ordinary.clientId,
    body: "어떤 색이 있나요?",
  });
  assert.deepEqual(errors, []);
});
