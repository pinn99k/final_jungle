import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h, Fragment, StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { createServer, type ViteDevServer } from "vite";
import type { Member } from "../api/auth";

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;

const jimin = (nickname: string): Member => ({
  id: 7,
  email: "jimin@example.com",
  nickname,
  role: "BUYER",
});
const hajun: Member = { ...jimin("하준"), id: 8, email: "hajun@example.com" };

let vite: ViteDevServer;
let open: (t: TestContext, mode?: typeof Fragment) => Promise<void>;
let changeInOtherTab: () => Promise<void>;
/** 물은 순서대로 담긴다. 답하는 순서는 시험이 정한다. */
let questions: ((answer: Member | "logged out" | "broken") => Promise<void>)[];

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
  const { MemberProvider, useMember } = await vite.ssrLoadModule(
    "/src/auth/member.tsx",
  );
  const { notifyNicknameChanged } = await vite.ssrLoadModule(
    "/src/auth/sessionSync.ts",
  );
  const Shown = () => {
    const member: Member | null | undefined = useMember();
    if (member === undefined) return "확인하는 중";
    return member ? `${member.id} ${member.email} ${member.nickname}` : "손님";
  };
  open = async (t, mode = Fragment) => {
    // 쿠키가 없으면 두 번째 요청이 첫 답을 기다린다. 다른 탭이 이미 열려 있으면 쿠키가 있다.
    window.document.cookie = "XSRF-TOKEN=a1";
    questions = [];
    t.mock.method(
      globalThis,
      "fetch",
      () =>
        new Promise<Response>((resolve, reject) => {
          questions.push(async (answer) => {
            if (answer === "broken") reject(new TypeError("끊김"));
            else if (answer === "logged out") {
              const error = { code: "UNAUTHORIZED", message: "막힘" };
              const body = { success: false, data: null, error };
              resolve(Response.json(body, { status: 401 }));
            } else {
              const body = { success: true, data: answer, error: null };
              resolve(Response.json(body));
            }
            await settle();
          });
        }),
    );
    const root = createRoot(main);
    t.after(() => act(() => root.unmount()));
    await act(async () =>
      root.render(h(mode, null, h(MemberProvider, null, h(Shown)))),
    );
    await settle();
  };
  changeInOtherTab = async () => {
    notifyNicknameChanged();
    await settle();
  };
});
after(async () => {
  await vite?.close();
  window.close();
});

const settle = () =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, 50)));
const shown = () => main.textContent;

test("T-369-7 처음 여는 탭의 첫 답이 늦게 와도 그사이 바꾼 닉네임이 보인다", async (t) => {
  await open(t);
  await changeInOtherTab();
  assert.equal(questions.length, 2);

  await questions[1](jimin("새 이름"));
  assert.equal(shown(), "7 jimin@example.com 새 이름");
  await questions[0](jimin("옛 이름"));

  assert.equal(shown(), "7 jimin@example.com 새 이름");
});

test("T-369-7 개발 모드에서 처음에 두 번 물어도 늦은 답이 새 닉네임을 덮지 않는다", async (t) => {
  await open(t, StrictMode);
  await changeInOtherTab();
  assert.equal(questions.length, 3);

  await questions[2](jimin("새 이름"));
  await questions[1](jimin("옛 이름"));
  await questions[0](jimin("옛 이름"));

  assert.equal(shown(), "7 jimin@example.com 새 이름");
});

test("T-369-7 개발 모드에서 먼저 물은 것이 실패해도 로그인한 사람이 보인다", async (t) => {
  await open(t, StrictMode);
  assert.equal(questions.length, 2);

  await questions[0]("broken");
  await questions[1](jimin("지민"));

  assert.equal(shown(), "7 jimin@example.com 지민");
});

test("T-369-7 처음 여는 탭에 답이 물은 순서대로 와도 새 닉네임이 보인다", async (t) => {
  await open(t);
  await changeInOtherTab();

  await questions[0](jimin("옛 이름"));
  await questions[1](jimin("새 이름"));

  assert.equal(shown(), "7 jimin@example.com 새 이름");
});

test("T-369-7 잇달아 바꾸면 먼저 물은 답이 늦게 와도 나중 닉네임이 보인다", async (t) => {
  await open(t);
  await questions[0](jimin("옛 이름"));
  await changeInOtherTab();
  await changeInOtherTab();

  await questions[2](jimin("나중 이름"));
  await questions[1](jimin("먼저 이름"));

  assert.equal(shown(), "7 jimin@example.com 나중 이름");
});

test("T-369-7 다시 읽지 못하면 첫 답이라도 보인다", async (t) => {
  await open(t);
  await changeInOtherTab();

  await questions[1]("broken");
  assert.equal(shown(), "확인하는 중");
  await questions[0](jimin("옛 이름"));

  assert.equal(shown(), "7 jimin@example.com 옛 이름");
});

test("T-369-7 첫 답을 받지 못해도 다시 읽은 것이 남는다", async (t) => {
  await open(t);
  await changeInOtherTab();

  await questions[1](jimin("새 이름"));
  await questions[0]("broken");

  assert.equal(shown(), "7 jimin@example.com 새 이름");
});

test("T-369-8 처음 여는 사이에 계정이 바뀌면 두 사람의 정보가 섞이지 않는다", async (t) => {
  await open(t);
  await changeInOtherTab();

  await questions[1](hajun);
  await questions[0](jimin("옛 이름"));

  assert.equal(shown(), "8 hajun@example.com 하준");
});

test("T-369-8 이미 아는 사람과 다른 사람의 답이 오면 이름을 바꾸지 않는다", async (t) => {
  await open(t);
  await questions[0](jimin("지민"));
  await changeInOtherTab();
  await questions[1](hajun);
  assert.equal(shown(), "7 jimin@example.com 지민");

  await changeInOtherTab();
  await questions[2]("logged out");
  assert.equal(shown(), "7 jimin@example.com 지민");
});

test("T-369-8 로그인하지 않은 탭은 다른 탭에서 닉네임을 바꿔도 손님으로 남는다", async (t) => {
  await open(t);
  await questions[0]("logged out");
  await changeInOtherTab();
  await questions[1](jimin("새 이름"));

  assert.equal(shown(), "손님");
});
