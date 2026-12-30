import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createRoot } from "react-dom/client";
import {
  createMemoryRouter,
  type DataRouter,
  Outlet,
  RouterProvider,
} from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Member } from "../api/auth";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
const member: Member = {
  id: 7,
  email: "host@example.com",
  nickname: "수아",
  role: "SHOWHOST",
};
const COUNT = "/api/notifications/unread-count";
const READ = "/api/notifications/read";
const LIST = "/api/notifications";

type Answer = { status: number; data?: unknown; code?: string };
const ok = (data: unknown): Answer => ({ status: 200, data });
const LOGGED_OUT: Answer = { status: 401, code: "UNAUTHORIZED" };
const NOT_MINE: Answer = { status: 403, code: "FORBIDDEN" };

let vite: ViteDevServer;
let show: (
  t: TestContext,
  answers: Record<string, () => Answer | Promise<Answer>>,
  path?: string,
) => Promise<void>;
let notifySessionChanged: () => void;
let router: DataRouter;
let asked: string[] = [];

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
  // 창이 있는 것으로 보고 읽히게, 위에서 창을 만든 뒤에 불러온다.
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const { queryClient } = await vite.ssrLoadModule("/src/api/queries.ts");
  const { MemberProvider } = await vite.ssrLoadModule("/src/auth/member.tsx");
  const { UserMenu } = await vite.ssrLoadModule("/src/app/UserMenu.tsx");
  const { NotificationsPage } = await vite.ssrLoadModule(
    "/src/pages/NotificationsPage.tsx",
  );
  ({ notifySessionChanged } = await vite.ssrLoadModule(
    "/src/auth/sessionSync.ts",
  ));
  const bar = h("div", null, h(UserMenu, { member }), h(Outlet));
  show = async (t, answers, path = "/notifications") => {
    window.document.cookie = "XSRF-TOKEN=a1";
    asked = [];
    t.mock.method(globalThis, "fetch", async (path: string) => {
      asked.push(path);
      const { status, data, code } =
        path === "/api/auth/me" ? ok(member) : await answers[path]();
      const body = code
        ? { success: false, data: null, error: { code, message: "막힘" } }
        : { success: true, data, error: null };
      return Response.json(body, { status });
    });
    // 실제 앱처럼 상단 바는 화면을 옮겨도 남고, 방송 화면으로 가면 새로 뜬다.
    router = createMemoryRouter(
      [
        {
          element: bar,
          children: [
            { path: "/", element: null },
            { path: "/notifications", element: h(NotificationsPage) },
          ],
        },
        {
          element: h("section", null, bar),
          children: [{ path: "/broadcasts/1", element: null }],
        },
      ],
      { initialEntries: [path] },
    );
    const root = createRoot(main);
    t.after(async () => {
      await act(() => root.unmount());
      queryClient.clear();
    });
    await act(async () =>
      root.render(
        h(
          QueryClientProvider,
          { client: queryClient },
          h(MemberProvider, null, h(RouterProvider, { router })),
        ),
      ),
    );
    await settle();
  };
});
after(async () => {
  await vite?.close();
  window.close();
});

const settle = () =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, 50)));
/** 가려졌던 탭으로 돌아온다. 30초를 기다리지 않고 수를 다시 묻는다. */
const comeBack = async () => {
  await act(async () =>
    window.dispatchEvent(new window.Event("visibilitychange")),
  );
  await settle();
};
const go = async (path: string) => {
  await act(() => router.navigate(path));
  await settle();
};
const badge = () =>
  main.querySelector("button[aria-expanded]")!.getAttribute("aria-label");
const rows = () => main.querySelectorAll("li").length;
const list = ok({
  notifications: [
    {
      id: 12,
      kind: "RECRUITMENT_CLOSED",
      targetId: 3,
      message: "지원한 모집이 마감됐어요",
      createdAt: "2026-12-30T00:00:00Z",
      read: false,
    },
  ],
  nextBefore: null,
});

function assertHidden(guide: RegExp) {
  assert.equal(rows(), 0);
  assert.equal(badge(), "내 정보");
  assert.doesNotMatch(main.textContent!, /지원한 모집이 마감됐어요/);
  assert.match(main.textContent!, guide);
}

for (const [answer, guide] of [
  [LOGGED_OUT, /다시 로그인해 주세요/],
  [NOT_MINE, /로그인한 계정이 바뀌었어요.*새로 고치기/],
] as const) {
  test(`T-341-6 목록을 보는 중 안 읽은 수가 ${answer.status}이면 목록과 수를 숨기고 다시 묻지 않는다`, async (t) => {
    // 읽는 사이에 하나가 더 와서 수가 1이다.
    let count = ok({ count: 1 });
    await show(t, {
      [LIST]: () => list,
      [READ]: () => ok({ count: 1 }),
      [COUNT]: () => count,
    });
    assert.equal(rows(), 1);
    assert.equal(badge(), "내 정보, 안 읽은 알림 1개");

    count = answer;
    await comeBack();
    assertHidden(guide);

    asked = [];
    await comeBack();
    assert.deepEqual(asked, []);
  });

  test(`T-341-6 읽음을 보냈는데 ${answer.status}이면 목록과 수를 숨긴다`, async (t) => {
    let reply!: (answer: Answer) => void;
    await show(t, {
      [LIST]: () => list,
      [READ]: () => new Promise((resolve) => (reply = resolve)),
      [COUNT]: () => ok({ count: 1 }),
    });
    assert.equal(rows(), 1);
    assert.equal(badge(), "내 정보, 안 읽은 알림 1개");

    await act(async () => reply(answer));
    await settle();
    assertHidden(guide);
  });

  test(`T-341-6 목록이 ${answer.status}이면 상단 바의 수도 숨긴다`, async (t) => {
    await show(t, {
      [LIST]: () => answer,
      [READ]: () => ok({ count: 0 }),
      [COUNT]: () => ok({ count: 1 }),
    });
    assertHidden(guide);
  });
}

test("T-341-6 다른 탭의 소식을 못 받아도, 토큰이 바뀐 것을 알면 묻지 않고 숨긴다", async (t) => {
  await show(t, {
    [LIST]: () => list,
    [READ]: () => ok({ count: 1 }),
    [COUNT]: () => ok({ count: 1 }),
  });
  assert.equal(rows(), 1);

  asked = [];
  window.document.cookie = "XSRF-TOKEN=b1";
  await comeBack();
  assertHidden(/로그인한 계정이 바뀌었어요/);
  assert.deepEqual(asked, []);
});

test("T-341-6 수를 잠깐 못 읽은 것으로는 목록을 숨기지 않는다", async (t) => {
  let count = ok({ count: 1 });
  await show(t, {
    [LIST]: () => list,
    [READ]: () => ok({ count: 1 }),
    [COUNT]: () => count,
  });
  count = { status: 429, code: "TOO_MANY_REQUESTS" };
  await comeBack();
  assert.equal(rows(), 1);
  assert.equal(badge(), "내 정보, 안 읽은 알림 1개");
});

for (const heard of [true, false]) {
  test(`T-341-6 다른 탭에서 같은 계정으로 다시 로그인했으면, ${heard ? "소식을 받은" : "소식을 못 받은"} 탭에서 나중에 연 목록도 숨긴다`, async (t) => {
    const answers = {
      [LIST]: () => list,
      [READ]: () => ok({ count: 1 }),
      [COUNT]: () => ok({ count: 1 }),
    };
    await show(t, answers, "/");
    assert.equal(badge(), "내 정보, 안 읽은 알림 1개");

    asked = [];
    window.document.cookie = "XSRF-TOKEN=a2";
    if (heard) await act(async () => notifySessionChanged());
    await settle();
    // 상단 바가 새로 떠도 끝난 세션으로 남는다.
    await go("/broadcasts/1");
    await go("/notifications");
    assertHidden(/로그인한 계정이 바뀌었어요.*새로 고치기/);
    assert.ok(!asked.includes(LIST) && !asked.includes(READ));
  });
}

test("T-341-6 다른 화면을 보다가 목록을 열어도, 그 뒤에 온 알림을 알린다", async (t) => {
  let count = 1;
  await show(
    t,
    {
      [LIST]: () => list,
      [READ]: () => ok({ count: (count = 0) }),
      [COUNT]: () => ok({ count }),
    },
    "/",
  );
  await go("/notifications");
  assert.equal(rows(), 1);
  assert.equal(badge(), "내 정보");

  count = 1;
  await comeBack();
  assert.equal(badge(), "내 정보, 안 읽은 알림 1개");
  assert.match(main.textContent!, /새 알림 보기/);
});
