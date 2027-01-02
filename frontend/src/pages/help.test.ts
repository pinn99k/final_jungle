import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h } from "react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Member } from "../api/auth";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
const jimin: Member = {
  id: 2,
  email: "buyer@example.com",
  nickname: "지민",
  role: "BUYER",
};

let vite: ViteDevServer;
let createRoot: typeof import("react-dom/client").createRoot;

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    HTMLElement: window.HTMLElement,
    IS_REACT_ACT_ENVIRONMENT: true,
  });
  ({ createRoot } = await import("react-dom/client"));
  vite = await createServer({
    configFile: false,
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
  });
});
after(async () => {
  await vite?.close();
  window.close();
});

const settle = () =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, 50)));

const click = async (element: Element) => {
  await act(async () => (element as HTMLElement).click());
  await settle();
};

/** 로그인하지 않은 브라우저로 연다. 서버에 물은 주소를 돌려준다. */
async function open(t: TestContext, path: string) {
  const asked: string[] = [];
  t.mock.method(globalThis, "fetch", async (url: string) => {
    asked.push(url);
    return Response.json(
      { success: false, data: null, error: { code: "UNAUTHORIZED" } },
      { status: 401 },
    );
  });
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const load = (module: string) => vite.ssrLoadModule(module);
  const { queryClient } = await load("/src/api/queries.ts");
  const { MemberProvider } = await load("/src/auth/member.tsx");
  const { HelpPage } = await load("/src/pages/HelpPage.tsx");
  const { Footer } = await load("/src/app/Footer.tsx");
  const { UserMenu } = await load("/src/app/UserMenu.tsx");
  const router = createMemoryRouter(
    [
      { path: "/help", element: h(HelpPage) },
      { path: "/footer", element: h(Footer) },
      { path: "/menu", element: h(UserMenu, { member: jimin }) },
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
  return { asked, router };
}

const section = (name: string) => {
  const found = [...main.querySelectorAll("section")].find(
    (one) => one.querySelector("h2")?.textContent === name,
  );
  assert.ok(found, `${name} 구역이 없음: ${main.textContent}`);
  return found;
};

/** App.tsx에 적힌 주소인지 본다. 틀 전체를 띄우지 않고도 없는 화면으로 가는 링크를 잡는다. */
async function assertScreen(to: string) {
  const app = await readFile(
    new URL("../app/App.tsx", import.meta.url),
    "utf8",
  );
  assert.ok(app.includes(`{ path: "${to}",`), `${to} 화면이 없음`);
}

test("T-370-7 로그인하지 않아도 공지와 질문이 보이고 눌러서 답을 펼치며, 서버에는 로그인만 확인한다", async (t) => {
  const { asked } = await open(t, "/help");
  assert.equal(main.querySelector("h1")!.textContent, "고객센터");
  assert.equal(section("공지사항").querySelectorAll("details").length, 3);
  assert.equal(section("자주 묻는 것").querySelectorAll("details").length, 10);
  assert.equal(main.querySelectorAll("details[open]").length, 0);

  const first = section("자주 묻는 것").querySelector("details")!;
  await click(first.querySelector("summary")!);
  assert.equal(first.open, true);
  assert.match(first.textContent!, /실제 돈은 나가지 않아요/);
  await click(first.querySelector("summary")!);
  assert.equal(first.open, false);

  for (const notice of section("공지사항").querySelectorAll("details")) {
    assert.ok(notice.querySelector("summary time[datetime]"));
  }
  assert.deepEqual([...new Set(asked)], ["/api/auth/me"]);
});

test("T-370-8 화면 맨 아래에서는 같은 창으로, 내 정보 메뉴에서는 새 창으로 고객센터에 간다", async (t) => {
  await assertScreen("/help");
  await t.test("맨 아래", async (t) => {
    const { router } = await open(t, "/footer");
    const link = main.querySelector('footer a[href="/help"]')!;
    assert.equal(link.textContent, "고객센터");
    assert.equal(link.getAttribute("target"), null);
    await click(link);
    assert.equal(router.state.location.pathname, "/help");
    assert.equal(main.querySelector("h1")!.textContent, "고객센터");
  });
  await t.test("내 정보 메뉴", async (t) => {
    await open(t, "/menu");
    await click(main.querySelector("button[aria-expanded]")!);
    const link = main.querySelector('a[href="/help"]')!;
    assert.equal(link.textContent, "고객센터");
    assert.equal(link.getAttribute("target"), "_blank");
  });
});

test("T-370-9 답을 못 찾으면 문의하기는 준비 중이라고 하고, 받지 못하는 메일 주소를 적지 않는다", async (t) => {
  await open(t, "/help");
  assert.match(
    main.textContent!,
    /찾는 답이 없나요\? 문의하기는 준비하고 있어요\./,
  );
  assert.doesNotMatch(main.innerHTML, /[\w.-]+@[\w-]+\.\w+|mailto:/);
});

test("T-370-10 공지는 최근 것이 위이고, 글 안의 링크는 모두 있는 화면으로 간다", async (t) => {
  await open(t, "/help");
  const dates = [...section("공지사항").querySelectorAll("time")].map((time) =>
    time.getAttribute("datetime")!,
  );
  assert.deepEqual(dates, [...dates].sort().reverse());

  const links = [...main.querySelectorAll("a")].map((link) =>
    link.getAttribute("href")!,
  );
  assert.deepEqual([...new Set(links)].sort(), ["/orders", "/privacy"]);
  for (const to of links) await assertScreen(to);
});
