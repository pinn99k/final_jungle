import assert from "node:assert/strict";
import { test, type TestContext } from "node:test";
import { chromium, type Page, type Route } from "playwright-core";
import { createServer } from "vite";

async function open(
  t: TestContext,
  role: string,
  width: number,
  respond: (route: Route, url: URL) => Promise<void>,
) {
  const server = await createServer({
    server: { host: "127.0.0.1", port: 0, watch: null, hmr: false },
  });
  t.after(() => server.close());
  await server.listen();
  const url = server.resolvedUrls!.local[0];
  const browser = await chromium.launch({ channel: "chrome" });
  t.after(() => browser.close());
  const page = await browser.newPage({
    viewport: { width, height: 850 },
    reducedMotion: "reduce",
  });
  page.setDefaultTimeout(10000);
  const member = { id: 3, role, nickname: "살구" };
  await page.routeWebSocket("**/ws", (ws) => ws.onMessage(() => {}));
  await page.route("**/*", (route) => {
    const address = new URL(route.request().url());
    if (!address.href.startsWith(url)) return route.abort();
    const path = address.pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/auth/me") return ok(route, member);
    if (path === "/api/recruitments")
      return ok(route, { recruitments: [], nextBefore: null });
    if (path.startsWith("/api/showhosts")) return respond(route, address);
    return ok(route, []);
  });
  await page.goto(url + "recruitments");
  return { page, member, url };
}

function ok(route: Route, data: unknown) {
  return route.fulfill({ json: { success: true, data, error: null } });
}

async function fits(page: Page) {
  assert.equal(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
    true,
  );
}

test("T-364-5 모바일에서 본인 소개를 고치고 저장 충돌과 계정 변경을 확인한다", async (t) => {
  let saved = { career: "", videoUrl: "", version: 0 };
  let writes = 0;
  const { page, member } = await open(
    t,
    "SHOWHOST",
    390,
    async (route, url) => {
      assert.equal(url.pathname, "/api/showhosts/me");
      if (route.request().method() === "PUT") {
        writes++;
        const edit = route.request().postDataJSON();
        if (edit.version !== saved.version)
          return route.fulfill({
            status: 409,
            json: {
              success: false,
              error: {
                code: "INVALID_STATE",
                message: "다른 창에서 저장했어요.",
              },
            },
          });
        saved = { ...edit, version: edit.version + 1 };
      }
      return ok(route, saved);
    },
  );
  await page.getByRole("link", { name: "내 소개 관리" }).click();
  await page.getByText(/모든 기업 회원/).waitFor();
  const career = page.getByLabel(/^경력/);
  const save = page.getByRole("button", { name: "소개 저장" });
  await career.fill("가구와 인테리어 방송을 3년간 진행했습니다.");
  await page.getByLabel(/^대표 영상 주소/).fill("https://youtu.be/01234ABCD56");
  await save.click();
  await page.getByText("소개를 저장했어요.").waitFor();
  assert.equal(saved.version, 1);
  assert.equal(saved.videoUrl, "https://youtu.be/01234ABCD56");
  await fits(page);
  await career.fill("두 번째 경력");
  await save.click();
  await page.getByText("소개를 저장했어요.").waitFor();
  assert.equal(saved.career, "두 번째 경력");
  saved = { ...saved, career: "다른 창의 경력", version: 3 };
  await career.fill("남아야 하는 글");
  await save.click();
  await page.getByText("다른 창에서 저장했어요.").waitFor();
  assert.equal(await career.inputValue(), "남아야 하는 글");
  await page.getByRole("button", { name: /최신 소개/ }).click();
  await page
    .locator("textarea")
    .filter({ hasText: "다른 창의 경력" })
    .waitFor();
  member.id = 7;
  await career.fill("다른 계정에 저장하면 안 되는 글");
  await save.click();
  await page.getByText(/계정이 바뀌었어요/).waitFor();
  assert.equal(writes, 3);
});

test("T-364-6 기업이 닉네임으로 찾고 자사 실적과 직접 쓴 소개를 구분한다", async (t) => {
  const first = {
    id: 10,
    nickname: "소이",
    broadcastCount: 5,
    recordedCount: 4,
    averageVisitors: 120.5,
    averageSales: 380000,
  };
  const zero = {
    id: 11,
    nickname: "진행자".repeat(12),
    broadcastCount: 1,
    recordedCount: 0,
    averageVisitors: null,
    averageSales: 0,
  };
  const fresh = {
    id: 12,
    nickname: "하늘",
    broadcastCount: 0,
    recordedCount: 0,
    averageVisitors: null,
    averageSales: null,
  };
  const rows = [first, zero, fresh];
  let fail = true;
  const { page, member, url } = await open(
    t,
    "COMPANY",
    1440,
    async (route, address) => {
      if (fail) return route.abort();
      if (address.pathname === "/api/showhosts") {
        return ok(
          route,
          rows.filter((r) =>
            r.nickname.includes(address.searchParams.get("name") ?? ""),
          ),
        );
      }
      const row = rows.find((r) => address.pathname.endsWith("/" + r.id));
      const established = row === first;
      return ok(route, {
        ...row,
        career: established
          ? "가구와 인테리어 방송 3년. 소파와 의자를 주로 소개합니다."
          : null,
        videoUrl: established
          ? "https://www.youtube.com/watch?v=01234ABCD56"
          : null,
        hasPublicProfile: established,
      });
    },
  );
  await page.getByRole("link", { name: "쇼호스트 찾기" }).click();
  const retry = page.getByRole("button", { name: "다시 불러오기" });
  await retry.waitFor();
  fail = false;
  await retry.click();
  await page.getByText("자사 방송 이력 없음").waitFor();
  await page.getByText("0원", { exact: true }).waitFor();
  await page.getByText("기록 없음", { exact: true }).waitFor();
  await fits(page);
  const input = page.getByRole("searchbox", { name: "쇼호스트 닉네임" });
  await input.fill("찾을수없음");
  await input.press("Enter");
  await page.getByText(/검색 결과가 없어요/).waitFor();
  await input.fill("소");
  await input.press("Enter");
  await page.getByRole("link", { name: /소이/ }).click();
  await page.getByText("살구가 집계한 자사 실적").waitFor();
  await page.getByText("380,000원").waitFor();
  const link = page.getByRole("link", { name: /유튜브/ });
  assert.equal(await link.getAttribute("target"), "_blank");
  assert.equal(
    await page
      .getByRole("link", { name: "공개 프로필 보기" })
      .getAttribute("href"),
    "/profiles/10",
  );
  await page.getByRole("link", { name: "검색 목록" }).click();
  assert.equal(await input.inputValue(), "소");
  await page.setViewportSize({ width: 390, height: 844 });
  await input.fill("");
  await input.press("Enter");
  await page.getByText("자사 방송 이력 없음").waitFor();
  await fits(page);
  await page.getByRole("link", { name: /하늘/ }).click();
  await page.getByText(/등록한 경력이 없어요/).waitFor();
  await page.getByText("등록된 대표 영상이 없어요.").waitFor();
  assert.equal(
    await page.getByRole("link", { name: "공개 프로필 보기" }).count(),
    0,
  );
  member.role = "BUYER";
  await page.goto(url + "recruitments/showhosts");
  await page.getByText(/기업 회원만/).waitFor();
});
