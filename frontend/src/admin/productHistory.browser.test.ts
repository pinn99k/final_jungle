import assert from "node:assert/strict";
import { test } from "node:test";
import { chromium } from "playwright-core";
import { createServer } from "vite";

test("T-427-1 T-427-2 T-427-5 검수 이력, 중지와 재승인, 충돌과 계정 전환", async (t) => {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const context = await browser.newContext();
  await context.addCookies([
    { name: "XSRF-TOKEN", value: "history-session", url },
  ]);
  const page = await context.newPage();
  page.setDefaultTimeout(6000);
  const admin = { id: 1, role: "ADMIN", nickname: "운영자" };
  const ai = {
    id: 48,
    productId: 208,
    name: "저소음 무선 키보드 크림 화이트",
    seller: "살구문구",
    reviewer: null,
    verdict: "MATCH",
    reason: null,
    createdAt: "2026-12-31T01:20:00Z",
    decidedAt: "2026-12-31T01:20:08Z",
  };
  const rejection = {
    ...ai,
    id: 47,
    productId: null,
    name: "손목 받침대 2개 세트",
    verdict: "MISMATCH",
    reviewer: "이운영",
    reason:
      "두 번째 사진은 다른 상품입니다.\n구성품 두 개가 모두 보이게 촬영해 주세요.",
    createdAt: "2026-12-30T07:06:00Z",
    decidedAt: "2026-12-30T08:04:00Z",
  };
  const detail = {
    price: 39500,
    kind: "키보드",
    description: "자판과 전용 수신기가 들어 있어요.",
    tags: ["사무용", "무선"],
    options: [{ stock: 5, size: null, color: null }],
    facts: {
      origin: null,
      features: [],
      notices: [{ label: "제조국", value: "대한민국" }],
    },
    photoCount: 1,
  };
  const history = "/api/admin/product-submissions";
  const searches: string[] = [];
  let failNext = true;
  const pendingRequests: number[] = [];
  let pendingCount = 201;
  const changes: { decision: string; reason: string; lastActionId: number }[] =
    [];
  let conflict = false;
  const actions = () =>
    changes
      .map((a, i) => ({
        ...a,
        id: i + 1,
        reviewer: admin.nickname,
        createdAt: ai.decidedAt,
      }))
      .reverse();
  await page.routeWebSocket("**/ws", (socket) => socket.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const request = route.request();
    if (!request.url().startsWith(url)) return route.abort();
    const { pathname, searchParams } = new URL(request.url());
    if (!pathname.startsWith("/api/")) return route.continue();
    const respond = (data: unknown) =>
      route.fulfill({ json: { success: true, data, error: null } });
    if (pathname === "/api/auth/me") return respond(admin);
    if (pathname === history && searchParams.get("q") === "장갑") {
      const requested = Number(searchParams.get("page"));
      pendingRequests.push(requested);
      const current = Math.min(requested, Math.ceil(pendingCount / 50));
      const after = (current - 1) * 50;
      return respond({
        pagination: { page: current, pageSize: 50, totalCount: pendingCount },
        items: Array.from(
          { length: Math.min(50, pendingCount - after) },
          (_, i) => ({
            ...ai,
            id: after + i + 1,
            name: "장갑 " + (after + i + 1),
            verdict: "UNCERTAIN",
            photoCount: 1,
          }),
        ),
      });
    }
    if (pathname === history)
      return respond({
        pagination: { page: 1, pageSize: 50, totalCount: 0 },
        items: [],
      });
    if (pathname === "/api/broadcasts") return respond([]);
    if (pathname === "/api/admin/products/208/actions") {
      if (request.method() === "GET")
        return respond({ items: actions(), nextBefore: null });
      if (conflict)
        return route.fulfill({
          status: 409,
          json: {
            success: false,
            data: null,
            error: { code: "INVALID_STATE", message: "처리됨" },
          },
        });
      changes.push(request.postDataJSON());
      return respond(null);
    }
    if (pathname === "/api/admin/products/208") return respond(detail);
    if (pathname === "/api/admin/products/208/images/0")
      return route.fulfill({
        path: "public/demo/desk-keyboard.jpg",
        contentType: "image/jpeg",
      });
    if (pathname === history + "/history") {
      const q = searchParams.get("q") ?? "";
      searches.push(q);
      if (q && q !== "#47")
        return respond({
          items: [],
          pagination: { page: 1, pageSize: 20, totalCount: 0 },
        });
      if (searchParams.get("status") === "REJECTED") {
        if (searchParams.get("page") === "2" && failNext) return route.abort();
        if (searchParams.get("page") === "2")
          return respond({
            items: [
              {
                ...rejection,
                id: 9,
                name: "수납 트레이",
                reason: "폭".repeat(300),
              },
            ],
            pagination: { page: 2, pageSize: 20, totalCount: 21 },
          });
        return respond({
          items: [rejection],
          pagination: { page: 1, pageSize: 20, totalCount: q ? 1 : 21 },
        });
      }
      if (searchParams.get("status") === "PUBLISHED")
        return respond({
          items: [
            {
              ...ai,
              id: null,
              productId: 305,
              verdict: null,
              decidedAt: null,
              name: "기존 코트",
              lastAction: null,
            },
            {
              ...ai,
              id: 99,
              productId: 400,
              reviewer: "이운영",
              name: "직접 승인한 셔츠",
              lastAction: null,
            },
          ],
          pagination: { page: 1, pageSize: 20, totalCount: 2 },
        });
      const lastAction = actions()[0] ?? null;
      const status = lastAction?.decision === "HOLD" ? "HELD" : "AI";
      return respond({
        items:
          searchParams.get("status") === status ? [{ ...ai, lastAction }] : [],
        pagination: {
          page: 1,
          pageSize: 20,
          totalCount: searchParams.get("status") === status ? 1 : 0,
        },
      });
    }
    return route.abort();
  });
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  const fits = async () =>
    assert.equal(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
      true,
    );
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(url + "admin?view=products");
  await page.getByText("검수를 기다리는 상품이 없어요.").waitFor();
  await t.test(
    "T-465-3 T-469-3 대기 신청을 순서대로 읽고 새로고침은 현재 페이지만 조회한다",
    async () => {
      const term = page.getByRole("searchbox");
      await term.fill("장갑");
      await term.press("Enter");
      await page.getByText("전체 201건 중 1–50건").waitFor();
      await page.getByText("1 / 5페이지").waitFor();
      await button("마지막").click();
      await page.getByText("장갑 201", { exact: true }).waitFor();
      assert.deepEqual(pendingRequests, [1, 5]);
      await fits();
      await button("처음").click();
      await page.getByText("장갑 1", { exact: true }).waitFor();
      for (const id of [1, 51, 101, 151, 201]) {
        if (id > 1) await button("다음").click();
        await page.getByText("장갑 " + id, { exact: true }).waitFor();
        assert.equal(
          await page.getByRole("button", { name: /검수하기/ }).count(),
          id === 201 ? 1 : 50,
        );
      }
      await fits();
      assert.ok(await button("다음").isDisabled());
      const refreshed = page.waitForResponse(
        (res) => new URL(res.url()).searchParams.get("page") === "5",
      );
      await button("새로고침").click();
      await refreshed;
      assert.deepEqual(pendingRequests, [1, 5, 1, 2, 3, 4, 5, 5]);
      const jump = page.getByLabel("이동할 페이지");
      await jump.fill("6");
      await jump.press("Enter");
      await page.getByText("1부터 5까지 숫자를 입력해 주세요.").waitFor();
      await jump.fill("1");
      await button("이동").click();
      await page.getByText("장갑 1", { exact: true }).waitFor();
      await page.setViewportSize({ width: 1440, height: 900 });
      await button("3페이지").click();
      await page.getByText("장갑 101", { exact: true }).waitFor();
      pendingCount = 100;
      await button("새로고침").click();
      await page.getByText("전체 100건 중 51–100건").waitFor();
      await page.getByText("2 / 2페이지").waitFor();
      assert.ok(await button("마지막").isDisabled());
      await button("검색 초기화").click();
      await page.setViewportSize({ width: 390, height: 844 });
      await page.getByText("검수를 기다리는 상품이 없어요.").waitFor();
      assert.equal(await button("이전").count(), 0);
    },
  );
  await t.test(
    "T-462-3 공개 상품에서 기존 상품과 직접 승인한 상품 모두 바로 중지할 수 있다",
    async () => {
      await button("공개 상품").click();
      await page.getByText("검수 이력 없음").waitFor();
      assert.ok(await button("기존 코트 판매 중지").isEnabled());
      assert.ok(await button("직접 승인한 셔츠 판매 중지").isEnabled());
      await fits();
    },
  );
  await button("반려").click();
  await page.getByText("이운영 · 반려").waitFor();
  await page.getByText("2026-12-30 17:04").waitFor();
  await page
    .getByText("두 번째 사진은 다른 상품입니다.", { exact: false })
    .waitFor();
  assert.equal(await button("상품 확인").count(), 0);
  await t.test(
    "T-465-2 상품 검수 다음 페이지 실패 시 다시 시도하고 업무 전환 후 위치를 유지한다",
    async () => {
      await button("다음").click();
      await page.getByText("검수 목록을 불러오지 못했어요.").waitFor();
      assert.ok(await button("이전").isEnabled());
      failNext = false;
      await button("다시 불러오기").click();
      await page.getByText("수납 트레이").waitFor();
      assert.equal(await page.getByText(rejection.name).count(), 0);
      assert.ok(await button("다음").isDisabled());
      await fits();
      const nav = page.getByRole("navigation", { name: "운영 업무" });
      await nav.getByRole("link", { name: "방송 중" }).click();
      await nav.getByRole("link", { name: "상품 검수" }).click();
      await page.getByText("수납 트레이").waitFor();
      await page.getByText("2 / 2페이지").waitFor();
    },
  );
  const query = page.getByRole("searchbox");
  await query.fill("  #47  ");
  await query.press("Enter");
  await page.getByText("1 / 1페이지").waitFor();
  await page.getByText(rejection.name).waitFor();
  assert.equal(searches.at(-1), "#47");
  await query.fill("없는 판매자");
  await button("검색").click();
  await button("검색 초기화").click();
  await button("AI 승인").click();
  await page.getByText(ai.name).waitFor();
  await page.getByText(/접수 #48 · 상품 208/).waitFor();
  await button("상품 확인").click();
  await page.getByText(detail.description).waitFor();
  await page.getByAltText(ai.name + " 사진 1").waitFor();
  await fits();
  await page.setViewportSize({ width: 1440, height: 960 });
  await fits();
  const stop = button(ai.name + " 판매 중지");
  await stop.click();
  const confirm = button("판매 중지 확정");
  assert.equal(await confirm.isDisabled(), true);
  await page
    .getByRole("textbox", { name: "판매 중지 사유" })
    .fill("  설명과 달라요  ");
  assert.equal(changes.length, 0);
  assert.ok(await confirm.isDisabled());
  await page.getByLabel("중지 사유 분류").selectOption("IMAGE_MISMATCH");
  await confirm.click();
  await page.getByText(/상품을 비공개로 바꾸고 새 주문을 막았어요/).waitFor();
  assert.deepEqual(changes, [
    {
      decision: "HOLD",
      category: "IMAGE_MISMATCH",
      reason: "설명과 달라요",
      lastActionId: 0,
    },
  ]);
  await button("판매 중지").click();
  await page.getByText("설명과 달라요").waitFor();
  await button("재승인 검토").click();
  await button("재승인 사유 작성").click();
  await page
    .getByRole("textbox", { name: "재승인 사유" })
    .fill("증빙 확인 완료");
  await button("재승인하고 공개").click();
  await page.getByText("재승인해 상품을 다시 공개했어요.").waitFor();
  assert.deepEqual(changes[1], {
    decision: "RESTORE",
    reason: "증빙 확인 완료",
    lastActionId: 1,
  });
  await button("AI 승인").click();
  await button("상품 확인").click();
  await page.getByText("증빙 확인 완료").waitFor();
  await page.getByText("설명과 달라요").waitFor();
  conflict = true;
  await stop.click();
  await page
    .getByRole("textbox", { name: "판매 중지 사유" })
    .fill("구성 재확인");
  await page.getByLabel("중지 사유 분류").selectOption("OTHER");
  await confirm.click();
  await page.getByText(/다른 운영자가 먼저 처리했어요/).waitFor();
  assert.equal(changes.length, 2);
  await button("상품 확인").click();
  await page.getByText(detail.description).waitFor();
  const other = await context.newPage();
  await other.goto(url + "demo/coat.svg");
  await other.evaluate(() =>
    localStorage.setItem("tcomuse-auth-changed", "logout"),
  );
  await page
    .getByText("로그인 정보가 바뀌었어요. 새로고침해 주세요.")
    .waitFor();
  assert.equal(await page.getByText(detail.description).count(), 0);
  assert.equal(await page.getByText(ai.name).count(), 0);
});
