import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-494-3, T-494-4 기업이 송출과 채팅을 유지하며 방송 질문과 일반 문의에 답한다", async (t) => {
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
  const title = "책상 위의 무선 키보드";
  const name = "저소음 무선 키보드";
  const createdAt = new Date().toISOString();
  const product = {
    id: 1,
    name,
    price: 32000,
    imageUrl: "/demo/desk-keyboard.jpg",
    introduced: true,
    material: null,
    sizeGuide: null,
    care: null,
    options: [],
  };
  const current = { productId: 1, offsetMs: 0, eventId: 1, endedMs: null };
  const first = {
    id: 31,
    productId: 1,
    productName: name,
    question: "충전 케이블도 들어 있나요?",
    optionId: null,
    color: null,
    size: null,
    isPublic: true,
    hidden: false,
    createdAt,
    answer: null,
    answeredAt: null,
    source: "LIVE_CHAT",
    broadcastId: 494,
  };
  const second = {
    ...first,
    id: 32,
    source: "LIVE_AI",
    question: "한 번 충전하면 몇 시간 써요?",
  };
  const privateRow = {
    ...first,
    id: 33,
    isPublic: false,
    broadcastId: null,
    source: "PRODUCT",
    question: "비공개로 문의합니다.",
  };
  type Room = typeof window & {
    listen: () => void;
    emit: (event: unknown) => void;
  };
  for (const width of [390, 1440]) {
    const direct = width === 390;
    const page = await browser.newPage({
      viewport: { width, height: direct ? 844 : 900 },
      hasTouch: direct,
      isMobile: direct,
    });
    page.setDefaultTimeout(12000);
    const errors: string[] = [];
    page.on("pageerror", (e) => errors.push(e.message));
    await page
      .context()
      .addCookies([{ name: "XSRF-TOKEN", value: crypto.randomUUID(), url }]);
    const hostId = direct ? 17 : 19;
    let status = "LIVE";
    let waiting: (typeof first)[] = [];
    const answers: unknown[] = [];
    let fail = true;
    let malformed = direct;
    await page.route("**/*", (route) => {
      const req = route.request();
      if (!req.url().startsWith(url)) return route.abort();
      const { pathname, searchParams } = new URL(req.url());
      if (pathname === "/src/live/realtime.ts")
        return route.fulfill({
          contentType: "application/javascript",
          body: `export function openRealtime(id,h) {
            window.emit = h.onNews;
            window.listen = h.onListening;
            return {close(){},send(){throw new Error("채팅에 답변 초안이 전송됨")}};
          }`,
        });
      if (!pathname.startsWith("/api/")) return route.continue();
      const ok = (data: unknown) =>
        route.fulfill({ json: { success: true, data, error: null } });
      if (pathname === "/api/seller/inquiries") {
        if (malformed) return ok(null);
        const scoped = searchParams.get("broadcastId");
        assert.ok(scoped === "494" || scoped === null);
        const items = scoped ? waiting : [privateRow, ...waiting];
        return ok({
          items: searchParams.get("answered") === "true" ? [] : items,
          nextCursor: null,
        });
      }
      if (pathname === "/api/seller/inquiries/voice")
        return ok({ enabled: status === "LIVE" });
      if (pathname === "/api/seller/inquiries/answers") {
        answers.push(req.postDataJSON());
        if (fail) {
          fail = false;
          return route.fulfill({
            status: 503,
            json: {
              success: false,
              error: { code: "INTERNAL_ERROR", message: "전송에 실패했어요." },
            },
          });
        }
        waiting = waiting.filter(
          (row) => !req.postDataJSON().inquiryIds.includes(row.id),
        );
        return ok(null);
      }
      const data: Record<string, unknown> = {
        "/api/auth/me": { id: 17, nickname: "판매자", role: "COMPANY" },
        "/api/broadcasts/mine": [{ id: 494, title, status, hostId, ai: null }],
        "/api/notifications/unread-count": { count: 0 },
        "": {
          id: 494,
          aiHosted: false,
          host: null,
          title,
          status,
          products: [product],
          current,
          companyNickname: "살구",
          startedAt: createdAt,
          endsAt: new Date(Date.now() + 3600000).toISOString(),
          endReason: null,
          playbackUrl: null,
          recorded: false,
          speechToText: false,
          sound: { off: false, version: 0, note: null },
          notice: null,
        },
        "/chats": [],
        "/live-metrics": {
          viewerCount: 12,
          likeCount: 5,
          orderCount: 1,
          salesAmount: 32000,
        },
        "/speech-listening": {
          listening: false,
          speechToText: false,
          revision: 1,
        },
        "/speech-warnings": { version: 0, open: [], released: null },
        "/timeline/settings": {
          enabled: false,
          autoSwitch: false,
          revision: "first",
          speechAvailable: false,
          topics: [],
        },
        "/timeline/marks": { marks: [], introductions: [current] },
      };
      return ok(data[pathname.replace("/api/broadcasts/494", "")] ?? null);
    });
    await page.goto(url + "studio/494");
    const camera = page.locator(
      "video[aria-label='내 카메라'][data-state='playing']",
    );
    if (direct) await camera.waitFor();
    const track = () =>
      camera.evaluate(
        (el: HTMLVideoElement) =>
          (el.srcObject as MediaStream).getVideoTracks()[0].id,
      );
    const before = direct ? await track() : null;
    const chat = page.getByLabel("채팅 쓰기");
    await chat.fill("작성 중인 채팅");
    await page
      .getByRole("button", { name: "라이브 Q&A", exact: true })
      .waitFor();
    if (direct) {
      // 문의 조회의 잘못된 응답 때문에 송출과 진행 도구까지 닫혀서는 안 된다.
      await page
        .getByRole("button", { name: "라이브 Q&A", exact: true })
        .click();
      const dialog = page.getByRole("dialog");
      await dialog.getByText("문의를 불러오지 못했어요.").waitFor();
      malformed = false;
      await dialog.getByRole("button", { name: "다시 불러오기" }).click();
      await dialog.getByText("답변을 기다리는 문의가 없어요.").waitFor();
      await page.keyboard.press("Escape");
      await dialog.waitFor({ state: "detached" });
      assert.equal(await track(), before);
    }
    waiting = [first];
    await page.evaluate(() =>
      (window as Room).emit({
        type: "CHAT_MESSAGES",
        data: {
          chats: [
            {
              id: 91,
              nickname: "구매자",
              body: "충전 케이블도 들어 있나요?",
              offsetMs: 100,
              questionProductId: 1,
            },
          ],
        },
      }),
    );
    const launcher = page.getByRole("button", {
      name: /라이브 Q&A, 답변 대기 1건/,
    });
    await launcher.click();
    const sheet = page.getByRole("dialog");
    const button = (name: string) =>
      sheet.getByRole("button", { name, exact: true });
    assert.equal(await sheet.getByText(privateRow.question).count(), 0);
    await button(first.question + " 답변하기").click();
    const reply = sheet.getByLabel("판매자 답변", { exact: true });
    const text = "블루투스 연결용 키보드와 충전 케이블이 함께 들어 있어요.";
    await reply.fill(text);
    await button("음성 답변").waitFor();
    waiting.push(second);
    const refreshed = page.waitForResponse(
      (response) =>
        response.url().includes("/api/seller/inquiries?") &&
        response.url().includes("broadcastId=494"),
    );
    await page.evaluate(() => (window as Room).listen());
    await refreshed;
    if (direct) await page.setViewportSize({ width: 320, height: 568 });
    assert.ok(await sheet.evaluate((el) => el.scrollWidth <= el.clientWidth));
    if (!direct)
      assert.ok(
        await sheet.evaluate(
          (el) => el.getBoundingClientRect().left > innerWidth / 2,
        ),
      );
    assert.equal(await reply.inputValue(), text);
    await button("답변 보내기").click();
    await sheet.getByText("전송에 실패했어요.").waitFor();
    assert.equal(await reply.inputValue(), text);
    await button("답변 보내기").click();
    await sheet.getByText("답변을 보냈어요.").waitFor();
    const sent = { inquiryIds: [31], answer: text };
    assert.deepEqual(answers, [sent, sent]);
    assert.equal(page.context().pages().length, 1);
    assert.equal(page.url(), url + "studio/494");
    if (direct) assert.equal(await track(), before);
    await page.keyboard.press("Escape");
    await sheet.waitFor({ state: "detached" });
    assert.equal(await chat.inputValue(), "작성 중인 채팅");
    await launcher.click();
    await button(second.question + " 답변하기").click();
    await reply.fill("완충하면 24시간 사용할 수 있어요.");
    await button("음성 답변").waitFor();
    status = "ENDED";
    await page.evaluate(() =>
      (window as Room).emit({
        type: "BROADCAST_ENDED",
        data: { endReason: "HOST" },
      }),
    );
    await sheet.getByText(/방송이 끝났어요/).waitFor();
    assert.equal(await button("음성 답변").count(), 0);
    assert.equal(await reply.inputValue(), "완충하면 24시간 사용할 수 있어요.");
    await button("답변 보내기").click();
    await sheet.getByText("답변을 보냈어요.").waitFor();
    await button("모든 상품 문의").click();
    await button(privateRow.question + " 답변하기").click();
    assert.equal(await button("음성 답변").count(), 0);
    await sheet.getByText("이 문의를 보낸 사람에게만 답해요.").waitFor();
    await page.keyboard.press("Escape");
    await sheet.waitFor({ state: "detached" });
    assert.equal(page.url(), url + "studio/494");
    assert.deepEqual(errors, []);
    await page.close();
  }
});
