import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

const COMPANY = 3;

const product = (id: number, name: string, stock: number) => ({
  id,
  name,
  imageUrl: `/demo/${id}.jpg`,
  price: 10_000,
  introduced: id === 1,
  options: [{ id: id * 10, color: null, size: null, stock }],
});

test("T-315-30 맡긴 기업만 시험 칸에서 일을 일으키고 진행자의 반응을 본다", async (t) => {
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

  let me: object | null = { id: COMPANY, role: "COMPANY", nickname: "살구" };
  let testing = true;
  let stock = 20;
  const sent: { path: string; body: unknown }[] = [];
  let tell: (type: string, data: object) => void = () => {};
  const line = (id: string, text: string) => ({
    id,
    text,
    sounds: [],
    startsInMs: 300,
    durationMs: 1_000,
    faces: [],
    energy: 1,
    gesture: "idle",
    productId: 1,
    replyTo: null,
  });
  await page.routeWebSocket("**/ws", (socket) => {
    socket.onMessage((message) => {
      const frame = String(message);
      if (frame.startsWith("CONNECT"))
        socket.send("CONNECTED\nversion:1.2\n\n\0");
      if (!frame.startsWith("SUBSCRIBE")) return;
      const subscription = /\nid:(.+)/.exec(frame)![1];
      socket.send(
        `RECEIPT\nreceipt-id:${/\nreceipt:(.+)/.exec(frame)![1]}\n\n\0`,
      );
      tell = (type, data) =>
        socket.send(
          `MESSAGE\nsubscription:${subscription}\nmessage-id:${type}\ndestination:/sub/broadcasts/7\n\n${JSON.stringify({ type, broadcastId: 7, data })}\0`,
        );
    });
  });
  await page.route(url + "api/**", (route) => {
    const request = route.request();
    const { pathname: path } = new URL(request.url());
    const ok = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (path === "/api/auth/me") return me ? ok(me) : route.abort();
    if (path === "/api/ai-broadcasts/availability")
      return ok({ open: true, leadMinutes: 1, testing });
    if (path === "/api/broadcasts/7/chats") return ok([]);
    if (path === "/api/broadcasts/7")
      return ok({
        id: 7,
        aiHosted: true,
        title: "겨울 옷",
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
        current: { productId: 1, eventId: 1, offsetMs: 0, endedMs: null },
        sound: { off: false, version: 0, note: null },
        products: [product(1, "울 코트", stock), product(2, "숏 패딩", 5)],
        host: { line: null, sounds: [], replies: [] },
      });
    if (path === "/api/ai-broadcasts/7/test-events") {
      const body = request.postDataJSON();
      sent.push({ path, body });
      if (body.kind === "JOIN_RUSH")
        return route.fulfill({
          status: 429,
          json: {
            success: false,
            data: null,
            error: { code: "TOO_MANY_ATTEMPTS", message: "방금 눌렀습니다." },
          },
        });
      return ok({
        questions:
          body.kind === "CHAT_RUSH"
            ? [{ nickname: "모카", text: "빨아도 돼요?" }]
            : [],
        price: body.kind === "DISCOUNT" ? 8_000 : null,
        restSeconds: 1,
      });
    }
    if (path === "/api/products/mine/1") {
      if (request.method() === "PATCH") {
        const body = request.postDataJSON();
        sent.push({ path, body });
        stock = body.stocks[0].to;
      }
      return ok({
        id: 1,
        name: "울 코트",
        price: 10_000,
        priceLocked: true,
        options: [{ id: 10, color: null, size: null, stock }],
      });
    }
    return route.abort();
  });
  await page.goto(url + "broadcasts/7");
  const draft = page.getByPlaceholder(/채팅|메시지/).first();
  await draft.fill("쓰던 글");
  await page.getByRole("tab", { name: "테스트" }).click();
  const panel = page.getByRole("region", { name: "테스트" });
  const log = panel.getByRole("list");
  const press = (name: string) =>
    panel.getByRole("button", { name, exact: false }).click();

  await press("주문 몰림");
  await log.getByText("진행자의 말을 기다리는 중").waitFor();
  tell("HOST_LINE", line("1", "주문이 한꺼번에 들어와요."));
  await log.getByText("주문이 한꺼번에 들어와요.").waitFor();
  assert.match(
    (await log.getByText(/초 뒤 말/).textContent())!,
    /^\d\.\d초 뒤/,
  );
  assert.deepEqual(sent.at(-1)!.body, { kind: "ORDER_RUSH", productId: 1 });
  assert.ok(
    await panel.getByRole("button", { name: "주문 몰림" }).isDisabled(),
    "쉬는 동안에는 못 누른다",
  );

  await press("댓글 몰림");
  await log.getByText("모카: 빨아도 돼요?").waitFor();
  assert.deepEqual(sent.at(-1)!.body, { kind: "CHAT_RUSH" });
  tell("HOST_LINE", line("2", "색상은 검은색이에요."));
  tell("HOST_LINE", {
    ...line("3", "모카님, 손으로 빨아 주세요."),
    replyTo: { nickname: "모카", text: "빨아도 돼요?" },
  });
  const chats = panel.getByRole("listitem").filter({ hasText: "댓글 몰림" });
  await chats.getByText("모카님, 손으로 빨아 주세요.").waitFor();
  assert.equal(
    await chats.getByText("색상은 검은색이에요.").count(),
    0,
    "물은 사람에게 한 답만 모은다",
  );
  await press("손님 몰림");
  await log.getByText("방금 눌렀습니다.").waitFor();
  await press("할인 시작");
  await log.getByText("알린 값 8,000원").waitFor();

  await press("거의 다 나감");
  await log.getByText("재고 20개 → 2개").waitFor();
  await press("품절");
  await log.getByText("재고 2개 → 0개").waitFor();
  tell("HOST_CUT", { lineId: "1", stopAfterMs: 100 });
  await log.getByText("하던 말을 끊었어요").waitFor();

  await page.getByRole("tab", { name: "채팅" }).click();
  assert.equal(await draft.inputValue(), "쓰던 글", "탭을 바꿔도 남는다");
  await page.reload();
  await page.getByRole("tab", { name: "테스트" }).click();
  await press("재고 모두 되돌리기");
  await log.getByText("재고 0개 → 20개").waitFor();

  for (const [who, on] of [
    [{ id: 2, role: "BUYER", nickname: "손님" }, true],
    [{ id: 4, role: "COMPANY", nickname: "다른 기업" }, true],
    [null, true],
    [{ id: COMPANY, role: "COMPANY", nickname: "살구" }, false],
  ] as const) {
    me = who;
    testing = on;
    await page.reload();
    await page.getByRole("tab", { name: "상품" }).waitFor();
    await page.waitForTimeout(300);
    assert.equal(
      await page.getByRole("tab", { name: "테스트" }).count(),
      0,
      JSON.stringify([who, on]),
    );
  }
});
