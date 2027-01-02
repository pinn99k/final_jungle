import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h, type ReactElement } from "react";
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
const hajun: Member = { ...jimin, id: 5, nickname: "하준" };
const WITHDRAWAL = "/api/auth/me/withdrawal";

type Answer = {
  status: number;
  data?: unknown;
  code?: string;
  message?: string;
};
const ok = (data: unknown): Answer => ({ status: 200, data });

let vite: ViteDevServer;
let createRoot: typeof import("react-dom/client").createRoot;
/** 서버가 보는 로그인. */
let loggedIn: Member | null;
let sent: { path: string; body: string }[] = [];
/** 화면을 처음부터 연 것. */
let moved: string[] = [];

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    HTMLElement: window.HTMLElement,
    HTMLInputElement: window.HTMLInputElement,
    IS_REACT_ACT_ENVIRONMENT: true,
    location: {
      origin: "http://localhost",
      replace: (to: string) => moved.push(to),
      reload: () => moved.push("reload"),
    },
  });
  // jsdom에는 대화 상자를 여는 기능이 없다.
  window.HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  window.HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  // React는 읽히는 때에 화면이 있는지 본다. 위의 것보다 먼저 읽으면 입력이 onChange로 이어지지 않는다.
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

/** 탭 하나를 새로 연다. 모듈도 새로 읽어 앞 시험의 '옮겨 가는 중'이 남지 않는다. */
async function open(
  t: TestContext,
  path: string,
  answers: Record<string, () => Answer> = {},
) {
  vite.moduleGraph.invalidateAll();
  window.document.cookie = "XSRF-TOKEN=a1";
  loggedIn = path === "/signup" ? null : jimin;
  sent = [];
  moved = [];
  t.mock.method(
    globalThis,
    "fetch",
    async (url: string, init?: RequestInit) => {
      if (init?.method) sent.push({ path: url, body: String(init.body) });
      const answer =
        url === "/api/auth/me" && !answers[url]
          ? loggedIn
            ? ok(loggedIn)
            : { status: 401, code: "UNAUTHORIZED" }
          : (answers[url]?.() ?? ok(null));
      const { status, data, code, message = "막힘" } = answer;
      const body = code
        ? { success: false, data: null, error: { code, message } }
        : { success: true, data, error: null };
      // 코드 없는 실패는 서버에 닿기 전에 만들어진 HTML이다.
      if (status >= 500 && !code) return new Response("<html>", { status });
      return Response.json(body, { status });
    },
  );
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const load = (module: string) => vite.ssrLoadModule(module);
  const { queryClient } = await load("/src/api/queries.ts");
  const { MemberProvider, useMember } = await load("/src/auth/member.tsx");
  const { MePage } = await load("/src/pages/MePage.tsx");
  const { SignupPage } = await load("/src/pages/SignupPage.tsx");
  const { TermsPage, PrivacyPage } = await load("/src/pages/LegalPages.tsx");
  const { Footer } = await load("/src/app/Footer.tsx");
  const sync = await load("/src/auth/sessionSync.ts");
  const { LoginPage } = await load("/src/pages/LoginPage.tsx");
  const { UserMenu } = await load("/src/app/UserMenu.tsx");
  const Name = () => h("p", { id: "name" }, useMember()?.nickname ?? "");
  const page = (element: ReactElement) =>
    h("div", null, h(Name), element, h(Footer));
  const router = createMemoryRouter(
    [
      { path: "/me", element: page(h(MePage)) },
      { path: "/signup", element: page(h(SignupPage)) },
      { path: "/login", element: h(LoginPage) },
      { path: "/menu", element: h(UserMenu, { member: jimin }) },
      { path: "/terms", element: page(h(TermsPage)) },
      { path: "/privacy", element: page(h(PrivacyPage)) },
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
  return sync;
}

const input = (selector: string) => {
  const found = main.querySelector<HTMLInputElement>(selector);
  assert.ok(found, `${selector} 칸이 없음: ${main.textContent}`);
  return found;
};
const type = async (selector: string, value: string) => {
  const field = input(selector);
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    "value",
  )!.set!;
  await act(async () => {
    setter.call(field, value);
    field.dispatchEvent(new window.Event("input", { bubbles: true }));
  });
};
const button = (label: string, inDialog = false) => {
  const found = [...main.querySelectorAll("button")].find(
    (one) => one.textContent === label && !!one.closest("dialog") === inDialog,
  );
  assert.ok(found, `${label} 버튼이 없음: ${main.textContent}`);
  return found;
};
const click = async (element: HTMLElement) => {
  await act(async () => element.click());
  await settle();
};
const withdraw = async (password = "my-password") => {
  await type('input[name="withdrawalPassword"]', password);
  await click(button("탈퇴하기"));
  await click(button("탈퇴하기", true));
};
const withdrawals = () => sent.filter(({ path }) => path === WITHDRAWAL);

test("T-435-18 가입 화면의 필수 두 칸은 꺼져 있고, 약관은 새 창으로 열며, 동의한 버전과 나이 확인을 보낸다", async (t) => {
  await open(t, "/signup");
  for (const name of ["terms", "over14"]) {
    const box = input(`input[name="${name}"]`);
    assert.equal(box.checked, false);
    assert.equal(box.required, true);
  }
  for (const to of ["/terms", "/privacy"]) {
    const link = main.querySelector(`form a[href="${to}"]`)!;
    assert.equal(link.getAttribute("target"), "_blank");
  }

  await type('input[name="email"]', "new@example.com");
  await type('input[name="password"]', "new-password");
  await type('input[name="passwordAgain"]', "new-password");
  await type('input[name="nickname"]', "새손님");
  await click(input('input[name="terms"]'));
  await click(input('input[name="over14"]'));
  await click(button("가입하기"));

  const body = JSON.parse(sent.at(-1)!.body);
  assert.equal(body.termsVersion, "2027-01-01");
  assert.equal(body.over14, true);
});

test("T-435-19 비밀번호를 적고 한 번 더 확인해야 탈퇴하고, 처음부터 열어 로그인 화면으로 간다", async (t) => {
  const sync = await open(t, "/me");
  let heard = 0;
  t.after(sync.watchWithdrawal(() => heard++));
  assert.equal(button("탈퇴하기").disabled, true);

  await type('input[name="withdrawalPassword"]', "my-password");
  await click(button("탈퇴하기"));
  await click(button("그대로 두기", true));
  assert.deepEqual(withdrawals(), []);

  await withdraw();

  assert.deepEqual(
    withdrawals().map(({ body }) => JSON.parse(body)),
    [{ password: "my-password" }],
  );
  // 탈퇴한 탭은 스스로 다시 읽지 않고 옮겨 가기만 한다.
  assert.deepEqual(moved, ["/login?withdrawn"]);
  assert.doesNotMatch(main.textContent!, /로그인한 계정이 바뀌었어요/);
  assert.equal(heard, 1);
});

for (const [name, code, message] of [
  ["비밀번호가 틀림", "VALIDATION_ERROR", "비밀번호가 맞지 않습니다."],
  ["여러 번 틀림", "TOO_MANY_ATTEMPTS", "5분 뒤 다시 시도해 주세요."],
  [
    "끝나지 않은 환불",
    "INVALID_STATE",
    "아직 끝나지 않은 결제나 환불이 있어요.",
  ],
]) {
  test(`T-435-20 ${name}: 까닭을 보이고 화면에 남는다`, async (t) => {
    await open(t, "/me", {
      [WITHDRAWAL]: () => ({ status: 409, code, message }),
    });
    await withdraw();
    assert.ok(main.textContent!.includes(message));
    assert.deepEqual(moved, []);
  });
}

test("T-435-20 그사이 로그인이 풀렸으면 보내지 않고 다시 로그인하라고 한다", async (t) => {
  await open(t, "/me");
  loggedIn = null;
  await withdraw();
  assert.deepEqual(withdrawals(), []);
  assert.match(main.textContent!, /다시 로그인해 주세요/);
});

test("T-435-21 다른 탭에서 계정이 바뀌었으면 그 계정을 탈퇴시키지 않는다", async (t) => {
  await open(t, "/me");
  // 소식을 듣지 못한 옛 화면에서 누른다.
  loggedIn = hajun;
  await withdraw();
  assert.deepEqual(withdrawals(), []);
  assert.match(main.textContent!, /로그인한 계정이 바뀌었어요/);
});

test("T-435-22 다른 탭에서 탈퇴하면 이 탭은 처음부터 다시 연다", async (t) => {
  const sync = await open(t, "/me");
  await act(async () => sync.notifyWithdrawn());
  await settle();
  assert.deepEqual(moved, ["reload"]);
});

test("T-435-22 탈퇴한 뒤 옛 화면에서 저장하면 보내지 않고 다시 로그인하라고 한다", async (t) => {
  await open(t, "/me");
  await type('input[name="nickname"]', "새이름");
  loggedIn = null;
  await click(button("닉네임 바꾸기"));
  assert.ok(!sent.some(({ path }) => path === "/api/auth/me/nickname"));
  assert.match(main.textContent!, /다시 로그인해 주세요/);
});

test("T-435-23 화면 아래에 운영하는 곳, 문의, 약관, 처리방침, 파는 곳, 테스트 결제, 사진 출처가 있다", async (t) => {
  await open(t, "/signup");
  const footer = main.querySelector("footer")!;
  assert.match(footer.textContent!, /운영 살구 · 문의 salgu@tcomuse\.test/);
  assert.match(footer.textContent!, /파는 곳은 각 기업/);
  assert.match(footer.textContent!, /테스트 결제/);
  assert.match(footer.textContent!, /Amazon Berkeley Objects.*CC BY 4\.0/);
  assert.ok(footer.querySelector('a[href="/terms"]'));
  assert.ok(footer.querySelector('a[href="/privacy"]'));
});

// 처리방침은 임시 계정(#485)을 적으며 버전이 올랐고, 약관은 그대로다.
for (const [path, expected, version] of [
  ["/terms", /만 14세 이상만 가입할 수 있습니다/, /2027년 1월 1일/],
  ["/privacy", /개인정보 보호 담당.*김민기/, /2027년 1월 2일/],
] as const) {
  test(`T-435-24 ${path}는 로그인 없이 보이고 채우지 않은 칸이 없다`, async (t) => {
    await open(t, path);
    assert.match(main.textContent!, expected);
    assert.match(main.textContent!, version);
    assert.doesNotMatch(main.textContent!, /[〔〕]/);
  });
}

/** 서버에 보낸 뒤 답이 끊긴 것. */
const lost = (then: () => void) => (): Answer => {
  then();
  throw new TypeError("fetch failed");
};
const NO_ENVELOPE: Answer = { status: 504 };

for (const [name, answer] of [
  ["답이 끊김", undefined],
  ["알 수 없는 답", NO_ENVELOPE],
] as const) {
  test(`T-435-26 ${name}: 아직 로그인해 있으면 탈퇴되지 않았다고 하고 다시 할 수 있다`, async (t) => {
    await open(t, "/me", {
      [WITHDRAWAL]: answer ? () => answer : lost(() => {}),
    });
    await withdraw();
    assert.match(main.textContent!, /아직 탈퇴되지 않았어요/);
    assert.deepEqual(moved, []);
    assert.equal(button("탈퇴하기").disabled, false);
  });
}

test("T-435-27 답을 못 받았는데 로그인이 없으면 됐을 수 있다고 하고, 다른 탭도 앞사람을 지운다", async (t) => {
  const sync = await open(t, "/me", {
    [WITHDRAWAL]: lost(() => (loggedIn = null)),
  });
  let heard = 0;
  t.after(sync.watchWithdrawal(() => heard++));
  await withdraw();
  assert.deepEqual(moved, ["/login?withdrawn=unknown"]);
  assert.equal(heard, 1);
});

test("T-435-28 로그인도 확인하지 못하면 확인하지 못했다고 하고, 다시 눌렀을 때 로그인이 없으면 됐을 수 있다고 한다", async (t) => {
  let isDown = false;
  await open(t, "/me", {
    [WITHDRAWAL]: lost(() => (isDown = true)),
    "/api/auth/me": () => {
      if (isDown) throw new TypeError("fetch failed");
      return loggedIn ? ok(loggedIn) : { status: 401, code: "UNAUTHORIZED" };
    },
  });
  await withdraw();
  assert.match(main.textContent!, /확인하지 못했어요/);
  assert.doesNotMatch(main.textContent!, /탈퇴했어요|아직 탈퇴되지/);
  assert.deepEqual(moved, []);

  isDown = false;
  loggedIn = null;
  await click(button("탈퇴하기"));
  await click(button("탈퇴하기", true));
  assert.deepEqual(moved, ["/login?withdrawn=unknown"]);
  assert.equal(withdrawals().length, 1);
});

for (const [search, expected] of [
  ["?withdrawn", /탈퇴했어요\. 로그인도 풀렸어요/],
  ["?withdrawn=unknown", /답은 받지 못했어요\. 됐을 수 있어요/],
] as const) {
  test(`T-435-29 로그인 화면은 ${search}에 맞는 말을 한다`, async (t) => {
    await open(t, `/login${search}`);
    assert.match(main.textContent!, expected);
  });
}

test("T-435-30 내 정보 메뉴에서 약관과 처리방침을 새 창으로 연다", async (t) => {
  await open(t, "/menu");
  await click(main.querySelector<HTMLButtonElement>("button[aria-expanded]")!);
  for (const to of ["/terms", "/privacy"]) {
    const link = main.querySelector(`a[href="${to}"]`);
    assert.equal(link?.getAttribute("target"), "_blank");
  }
});
