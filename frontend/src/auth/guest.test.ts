import assert from "node:assert/strict";
import { after, before, test, type TestContext } from "node:test";
import { JSDOM } from "jsdom";
import { act, createElement as h, type ReactElement } from "react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { createServer, type ViteDevServer } from "vite";
import type { Member } from "../api/auth";
import type { BroadcastProduct } from "../api/broadcasts";

// 임시 계정(#485). 서버는 가짜이고, 화면을 새로 여는 것은 moved에 적는다.

const { window } = new JSDOM("<main></main>", { url: "http://localhost/" });
const main = window.document.querySelector("main")!;
const jimin: Member = {
  id: 2,
  email: "buyer@example.com",
  nickname: "지민",
  role: "BUYER",
  expiresAt: null,
};
const guest: Member = {
  id: 7,
  email: null,
  nickname: "포근한 살구 4821",
  role: "BUYER",
  expiresAt: "2027-01-03T11:00:00Z",
};
const PADDING: BroadcastProduct = {
  id: 9,
  name: "숏 패딩",
  imageUrl: "/b.svg",
  price: 39_000,
  material: null,
  care: null,
  sizeGuide: null,
  introduced: true,
  options: [{ id: 90, color: null, size: null, stock: 5 }],
};
const START = "/api/auth/guest";

type Answer =
  | { status: number; data?: unknown; code?: string }
  | "lost"
  /** fail()을 부를 때까지 답하지 않는다. */
  | "hang";
const ok = (data: unknown): Answer => ({ status: 200, data });

let vite: ViteDevServer;
let createRoot: typeof import("react-dom/client").createRoot;
/** 서버가 보는 로그인. */
let loggedIn: Member | null;
let sent: { method: string; path: string; body: unknown }[] = [];
/** 화면을 처음부터 연 것. */
let moved: string[] = [];
/** 지금 보고 있는 주소. */
let path: () => string;
/** "hang"인 요청을 서버 오류로 끝낸다. */
let fail: () => void;
const starts = () => sent.filter(({ path }) => path === START);

before(async () => {
  Object.assign(globalThis, {
    window,
    document: window.document,
    sessionStorage: window.sessionStorage,
    HTMLElement: window.HTMLElement,
    HTMLInputElement: window.HTMLInputElement,
    IS_REACT_ACT_ENVIRONMENT: true,
    requestAnimationFrame: (run: () => void) => setTimeout(run, 0),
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
  Object.assign(globalThis, {
    ResizeObserver: class {
      observe() {}
      disconnect() {}
    },
  });
  window.HTMLElement.prototype.scrollTo = () => {};
  window.HTMLElement.prototype.scrollIntoView = () => {};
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

const settle = (ms = 50) =>
  act(() => new Promise<void>((resolve) => setTimeout(resolve, ms)));

type Screen = "chat" | "shop" | "me" | "logout" | "privacy" | "address";

/** 탭 하나를 새로 연다. */
async function open(
  t: TestContext,
  screen: Screen,
  member: Member | null,
  answers: Record<string, () => Answer> = {},
) {
  vite.moduleGraph.invalidateAll();
  window.document.cookie = "XSRF-TOKEN=a1";
  loggedIn = member;
  sent = [];
  moved = [];
  t.mock.method(console, "warn", () => {});
  t.mock.method(
    globalThis,
    "fetch",
    async (url: string, init: RequestInit = {}) => {
      const method = init.method ?? "GET";
      if (method !== "GET") {
        const body = init.body ? JSON.parse(String(init.body)) : undefined;
        sent.push({ method, path: url, body });
      }
      const answer =
        answers[url]?.() ??
        (url === "/api/auth/me"
          ? loggedIn
            ? ok(loggedIn)
            : { status: 401, code: "UNAUTHORIZED" }
          : url === "/api/addresses" || url.endsWith("/chats")
            ? ok([])
            : ok(null));
      if (answer === "lost") throw new TypeError("fetch failed");
      if (answer === "hang") {
        return new Promise<Response>((resolve) => {
          fail = () =>
            resolve(
              Response.json(
                {
                  success: false,
                  data: null,
                  error: { code: "INTERNAL_ERROR", message: "막힘" },
                },
                { status: 500 },
              ),
            );
        });
      }
      const { status, data, code } = answer;
      return Response.json(
        code
          ? { success: false, data: null, error: { code, message: "막힘" } }
          : { success: true, data, error: null },
        { status },
      );
    },
  );
  const { QueryClientProvider } = await import("@tanstack/react-query");
  const load = (module: string) => vite.ssrLoadModule(module);
  const { queryClient } = await load("/src/api/queries.ts");
  const { MemberProvider, useMember } = await load("/src/auth/member.tsx");

  let element: () => ReactElement | null;
  if (screen === "chat") {
    const { ChatArea } = await load("/src/broadcast/ChatArea.tsx");
    const live = {
      connection: "open",
      listening: 1,
      listeningAt: 0,
      subscribe: () => () => {},
      send: () => true,
    };
    element = () =>
      h(ChatArea, {
        broadcast: { id: 3, status: "LIVE" },
        notice: null,
        live,
      });
  } else if (screen === "shop") {
    const { useOrder } = await load("/src/order/useOrder.ts");
    const { OrderSheet } = await load("/src/order/OrderSheet.tsx");
    const Shop = () => {
      const order = useOrder(3, [PADDING], false);
      return h(
        "div",
        null,
        h("button", { onClick: () => order.open(PADDING) }, "구매"),
        order.sheet &&
          h(OrderSheet, {
            ...order.sheet,
            seller: "살구",
            onChoose: order.choose,
            onChooseAddress: order.chooseAddress,
            onConfirm: order.confirm,
            onLeave: order.keep,
            onReload: order.reload,
            onClose: order.close,
          }),
      );
    };
    element = () => h(Shop);
  } else if (screen === "me") {
    const { MePage } = await load("/src/pages/MePage.tsx");
    element = () => h(MePage);
  } else if (screen === "logout") {
    const { LogoutButton } = await load("/src/app/LogoutButton.tsx");
    const Out = () => {
      const now = useMember();
      return now ? h(LogoutButton, { member: now, className: "" }) : null;
    };
    element = () => h(Out);
  } else if (screen === "address") {
    const { AddressForm } = await load("/src/address/AddressForm.tsx");
    element = () =>
      h(AddressForm, {
        memberId: member!.id,
        editing: member!.nickname === "고치는 중" ? SAVED : undefined,
        onSaved: () => {},
      });
  } else {
    const { PrivacyPage } = await load("/src/pages/LegalPages.tsx");
    element = () => h(PrivacyPage);
  }
  const Page = () => element();
  const router = createMemoryRouter([
    { path: "/", element: h(Page) },
    // 링크를 눌러도 화면이 남아 있게 한다.
    { path: "/login", element: h(Page) },
    { path: "/signup", element: h(Page) },
  ]);
  path = () => router.state.location.pathname;
  const root = createRoot(main);
  t.after(async () => {
    await act(() => root.unmount());
    queryClient.clear();
    window.sessionStorage.clear();
  });
  const render = async () => {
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
  await render();
}

const SAVED = {
  id: 5,
  recipient: "가짜집",
  phone: "01000000000",
  zonecode: "00000",
  address: "시험시 가짜로 1",
  detail: "",
  isDefault: true,
  version: 1,
};

const text = () => main.textContent!;
const found = (label: string) =>
  [...main.querySelectorAll("button")].find(
    (one) => one.textContent === label && !one.disabled,
  );
const button = (label: string) => {
  const one = found(label);
  assert.ok(one, `${label} 버튼이 없음: ${text()}`);
  return one;
};
const click = async (element: HTMLElement) => {
  await act(async () => element.click());
  await settle();
};
const box = (name: string) =>
  main.querySelector<HTMLInputElement>(`input[name="${name}"]`)!;
const agree = async () => {
  await click(box("terms"));
  await click(box("over14"));
};
const dialog = () => main.querySelector("dialog");

test("T-485-19 채팅하기를 누르면 두 칸이 꺼진 창이 열리고, 체크해야 보내고, 만든 뒤 화면을 새로 연다", async (t) => {
  await open(t, "chat", null, {
    [START]: () => ({ status: 201, data: guest }),
  });
  assert.doesNotMatch(text(), /로그인하고 채팅하기/);
  await click(button("채팅하기"));
  assert.equal(dialog()!.open, true);
  assert.match(text(), /24시간 뒤에 계정이 사라져요/);
  assert.match(text(), /로그아웃하면 다시 들어올 수 없어요/);
  assert.match(text(), /닉네임과 동의 기록을 어떻게 쓰는지는/);
  for (const name of ["terms", "over14"]) {
    assert.equal(box(name).checked, false);
    assert.equal(box(name).required, true);
  }
  assert.deepEqual(
    [...dialog()!.querySelectorAll("a")]
      .map((a) => a.getAttribute("href"))
      .filter((to) => to === "/login" || to === "/signup"),
    ["/login", "/signup"],
  );

  await click(button("시작하기"));
  assert.equal(starts().length, 0);

  await agree();
  await click(button("시작하기"));
  assert.deepEqual(starts()[0].body, {
    termsVersion: "2027-01-01",
    over14: true,
  });
  assert.deepEqual(moved, ["reload"]);
});

test("T-485-20 시작하기를 거듭 눌러도 한 번만 보낸다", async (t) => {
  await open(t, "chat", null);
  await click(button("채팅하기"));
  await agree();
  const start = button("시작하기");
  await act(async () => {
    start.click();
    start.click();
  });
  await settle();
  assert.equal(starts().length, 1);
});

test("T-485-20 보내는 동안에는 로그인과 가입으로 옮겨 가지 않고, 실패하면 다시 갈 수 있다", async (t) => {
  await open(t, "chat", null, { [START]: () => "hang" });
  await click(button("채팅하기"));
  await agree();
  const links = () =>
    ["/login", "/signup"].map((to) =>
      dialog()!.querySelector<HTMLAnchorElement>(`a[href="${to}"]`)!,
    );
  await click(button("시작하기"));
  for (const link of links()) {
    assert.equal(link.getAttribute("aria-disabled"), "true");
    // Enter로 눌러도 click이 온다.
    await click(link);
    assert.equal(path(), "/");
  }

  fail();
  await settle();
  for (const link of links()) {
    assert.equal(link.getAttribute("aria-disabled"), null);
  }
  await click(links()[0]);
  assert.equal(path(), "/login");
});

test("T-485-21 실패하면 창 안에 까닭을 보이고, 체크는 남고, 다시 누를 수 있다", async (t) => {
  let tries = 0;
  await open(t, "chat", null, {
    [START]: () =>
      ++tries === 1
        ? { status: 429, code: "TOO_MANY_ATTEMPTS" }
        : { status: 201, data: guest },
  });
  await click(button("채팅하기"));
  await agree();
  await click(button("시작하기"));
  assert.match(dialog()!.textContent!, /막힘/);
  assert.equal(box("terms").checked, true);
  assert.equal(box("over14").checked, true);
  assert.deepEqual(moved, []);

  await click(button("시작하기"));
  assert.deepEqual(moved, ["reload"]);
});

test("T-485-22 다른 탭에서 이미 시작했으면 만들지 않고 화면만 새로 연다", async (t) => {
  await open(t, "chat", null, {
    [START]: () => ({ status: 409, code: "INVALID_STATE" }),
  });
  await click(button("채팅하기"));
  await agree();
  await click(button("시작하기"));
  assert.deepEqual(moved, ["reload"]);
  assert.doesNotMatch(text(), /막힘/);
});

test("T-485-23 답을 못 받았으면 만들어졌는지 묻고, 만들어졌으면 화면을 새로 연다", async (t) => {
  await open(t, "chat", null, {
    [START]: () => {
      loggedIn = guest;
      return "lost";
    },
  });
  await click(button("채팅하기"));
  await agree();
  await click(button("시작하기"));
  assert.deepEqual(moved, ["reload"]);
});

test("T-485-23 답을 못 받았고 만들어지지 않았으면 창에 남는다", async (t) => {
  await open(t, "chat", null, { [START]: () => "lost" });
  await click(button("채팅하기"));
  await agree();
  await click(button("시작하기"));
  assert.deepEqual(moved, []);
  assert.equal(dialog()!.open, true);
  assert.ok(found("시작하기"));
});

test("T-485-24 구매 창에서 시작하면 고르던 것을 남기고, 새로 연 화면에서 이어진다", async (t) => {
  await open(t, "shop", null, {
    [START]: () => ({ status: 201, data: guest }),
  });
  await click(button("구매"));
  assert.match(text(), /가입 없이 살 수 있어요/);
  await settle(600);
  await click(button("바로 구매하기"));
  assert.match(
    window.sessionStorage.getItem("orderAttempts")!,
    /"productId":9/,
  );
  await agree();
  await click(button("시작하기"));
  assert.deepEqual(moved, ["reload"]);
  // 새로 연 화면에서도 남아 있어야 useOrder가 창을 다시 연다.
  assert.match(
    window.sessionStorage.getItem("orderAttempts")!,
    /"productId":9/,
  );
});

test("T-485-24 시작 창만 닫으면 구매 창은 남는다", async (t) => {
  await open(t, "shop", null);
  await click(button("구매"));
  await settle(600);
  await click(button("바로 구매하기"));
  // 구매 창에도 닫기가 있어 안쪽 창의 것을 누른다.
  const close = [...main.querySelectorAll("dialog dialog button")].find(
    (one) => one.textContent === "닫기",
  ) as HTMLButtonElement;
  await click(close);
  assert.equal(main.querySelectorAll("dialog").length, 1);
  assert.equal(dialog()!.open, true);
  assert.ok(found("바로 구매하기"));
});

test("T-485-25 임시 계정의 내 정보에는 사라지는 때가 보이고, 비밀번호 없이 탈퇴한다", async (t) => {
  await open(t, "me", guest);
  assert.match(text(), /1월 3일 오후 8:00에 사라져요/);
  assert.doesNotMatch(text(), /비밀번호|맞춤 추천/);
  assert.equal(main.querySelector('input[type="password"]'), null);

  await click(button("탈퇴하기"));
  const confirm = [...main.querySelectorAll("dialog button")].find(
    (one) => one.textContent === "탈퇴하기",
  ) as HTMLButtonElement;
  assert.equal(
    sent.filter(({ path }) => path.endsWith("withdrawal")).length,
    0,
  );
  await click(confirm);
  assert.deepEqual(
    sent.filter(({ path }) => path.endsWith("withdrawal")).map((s) => s.body),
    [{}],
  );
});

test("T-485-25 보통 회원의 내 정보는 그대로다", async (t) => {
  await open(t, "me", jimin);
  assert.doesNotMatch(text(), /사라져요/);
  assert.ok(main.querySelector('input[name="withdrawalPassword"]'));
  assert.match(text(), /비밀번호/);
});

test("T-485-26 임시 계정은 로그아웃하기 전에 다시 들어올 수 없다고 묻는다", async (t) => {
  await open(t, "logout", guest);
  await click(button("로그아웃"));
  assert.equal(dialog()!.open, true);
  assert.match(
    dialog()!.textContent!,
    /다시 들어올 수 없고, 주문도 볼 수 없어요/,
  );
  assert.equal(sent.length, 0);
});

test("T-485-27 임시 계정이 새 배송지를 적을 때만 체험용 주소를 넣을 수 있다", async (t) => {
  await open(t, "address", guest);
  await click(button("체험용 주소 넣기"));
  const value = (name: string) =>
    main.querySelector<HTMLInputElement>(`input[name="${name}"]`)?.value;
  assert.deepEqual(
    [...main.querySelectorAll("input")].map((one) => one.value).slice(0, 4),
    ["체험 손님", "010-0000-0000", "00000", "체험용 주소"],
    `${value("recipient")}`,
  );
  // 저장은 사람이 누른다.
  assert.equal(sent.length, 0);
});

test("T-485-27 보통 회원에게는 체험용 주소가 없다", async (t) => {
  await open(t, "address", jimin);
  assert.equal(found("체험용 주소 넣기"), undefined);
});

test("T-485-27 고칠 때는 체험용 주소가 없다", async (t) => {
  await open(t, "address", { ...guest, nickname: "고치는 중" });
  assert.equal(found("체험용 주소 넣기"), undefined);
});

test("T-485-28 풀린 로그인으로 올린 글은 로그인이 풀렸다고 알린다", async (t) => {
  await open(t, "chat", guest);
  const input = main.querySelector<HTMLInputElement>("input")!;
  const set = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    "value",
  )!.set!;
  await act(async () => {
    set.call(input, "안녕하세요");
    input.dispatchEvent(new window.Event("input", { bubbles: true }));
  });
  // 계정이 지워졌다. 서버는 답 없이 연결을 끊는다.
  loggedIn = null;
  await act(async () => input.closest("form")!.requestSubmit());
  await settle(3_300);
  assert.match(text(), /로그인이 풀렸어요/);
});

test("T-485-29 처리방침에 임시 계정에서 받는 것과 지우는 때를 적는다", async (t) => {
  await open(t, "privacy", null);
  assert.match(text(), /2027년 1월 2일/);
  assert.match(text(), /임시 계정: 자동으로 정한 닉네임/);
  assert.match(text(), /만든 때부터 24시간/);
  assert.match(text(), /임시 계정 시작 시도/);
  assert.match(text(), /12시간\(임시 계정은 24시간\)이 지나면 풀립니다/);
});

/** 구매 창에서 결제하기를 눌렀는데 그사이 로그인이 풀렸다. */
async function lostWhileBuying(t: TestContext, member: Member) {
  await open(t, "shop", member, {
    "/api/addresses": () => ok([SAVED]),
    "/api/orders": () => ({ status: 401, code: "UNAUTHORIZED" }),
  });
  await click(button("구매"));
  await settle(600);
  const pay = [...main.querySelectorAll("button")].find((one) =>
    one.textContent!.endsWith("결제하기"),
  );
  assert.ok(pay && !pay.disabled, `결제 버튼이 없음: ${text()}`);
  await click(pay);
  await settle(600);
}

test("T-485-30 로그인이 풀린 보통 회원에게는 로그인 링크를 보이고 시작 창을 권하지 않는다", async (t) => {
  await lostWhileBuying(t, jimin);
  assert.match(text(), /로그인하면 주문할 수 있어요/);
  assert.match(text(), /로그인하면 이 방송과 고른 상품으로 돌아와요/);
  assert.doesNotMatch(text(), /바로 구매하기|가입 없이/);
  const link = main.querySelector<HTMLAnchorElement>('a[href="/login"]');
  assert.ok(link, `로그인 링크가 없음: ${text()}`);
  window.sessionStorage.clear();
  await click(link);
  assert.match(
    window.sessionStorage.getItem("orderAttempts")!,
    /"productId":9/,
  );
  assert.equal(starts().length, 0);
});

test("T-485-30 로그인이 풀린 임시 계정에게는 바로 구매하기를 보인다", async (t) => {
  await lostWhileBuying(t, guest);
  assert.match(text(), /시작하면 주문할 수 있어요/);
  assert.equal(main.querySelector('a[href="/login"]'), null);
  await click(button("바로 구매하기"));
  assert.equal(main.querySelectorAll("dialog").length, 2);
});

/** 구매 창을 연 채로 다른 탭에서 로그인이 바뀌었다. */
async function changedElsewhere(
  t: TestContext,
  member: Member,
  after: Member | null,
  answers: Record<string, () => Answer> = {},
) {
  await open(t, "shop", member, {
    "/api/addresses": () => ok([SAVED]),
    ...answers,
  });
  const sync = await vite.ssrLoadModule("/src/auth/sessionSync.ts");
  await click(button("구매"));
  await settle(600);
  return async () => {
    loggedIn = after;
    await act(async () => sync.notifySessionChanged());
    await settle(600);
  };
}
const pay = async () => {
  const found = [...main.querySelectorAll("button")].find((one) =>
    one.textContent!.endsWith("결제하기"),
  );
  assert.ok(found && !found.disabled, `결제 버튼이 없음: ${text()}`);
  await click(found);
  await settle(600);
};
const keptAttempt = () =>
  JSON.parse(window.sessionStorage.getItem("orderAttempts")!).at(-1);

test("T-485-33 임시 계정은 받는 곳을 읽다 로그인이 풀려도 바로 구매하기로 이어 간다", async (t) => {
  const end = await changedElsewhere(t, guest, null);
  await end();
  assert.match(text(), /시작하면 주문할 수 있어요/);
  assert.match(text(), /가입 없이 살 수 있어요/);
  assert.doesNotMatch(text(), /다시 로그인|받는 곳|로그인이 풀렸어요/);
  window.sessionStorage.clear();
  await click(button("바로 구매하기"));
  assert.equal(keptAttempt().productId, 9);
  assert.equal(keptAttempt().buyerId, null);
  assert.equal(main.querySelectorAll("dialog").length, 2);
});

test("T-485-33 안 된 것을 아는 주문은 보낸 사람을 지워 남겨, 새 계정에서 이어진다", async (t) => {
  const end = await changedElsewhere(t, guest, null, {
    "/api/orders": () => ({ status: 409, code: "ADDRESS_CHANGED" }),
  });
  await pay();
  await end();
  await click(button("바로 구매하기"));
  assert.equal(keptAttempt().buyerId, null);
});

test("T-485-33 답을 모르는 주문은 새 주문으로 바꾸지 않는다", async (t) => {
  const end = await changedElsewhere(t, guest, null, {
    "/api/orders": () => "lost",
  });
  await pay();
  await end();
  assert.equal(found("바로 구매하기"), undefined);
  assert.equal(keptAttempt().buyerId, guest.id);
});

test("T-485-33 보통 회원은 다시 로그인이고, 계정이 바뀐 것은 새로 고치기다", async (t) => {
  const end = await changedElsewhere(t, jimin, null);
  await end();
  assert.match(text(), /다시 로그인/);
  assert.equal(found("바로 구매하기"), undefined);
});

test("T-485-33 임시 계정도 계정이 바뀐 것은 새로 고치기다", async (t) => {
  const end = await changedElsewhere(t, guest, jimin);
  await end();
  assert.ok(found("새로 고치기"));
  assert.equal(found("바로 구매하기"), undefined);
});

test("T-485-35 시간이 지난 계정이라는 답이면 새로 고치지 않고 창에 까닭을 남긴다", async (t) => {
  await open(t, "chat", null, {
    [START]: () => ({ status: 409, code: "GUEST_EXPIRED" }),
  });
  await click(button("채팅하기"));
  await agree();
  await click(button("시작하기"));
  assert.deepEqual(moved, []);
  assert.equal(dialog()!.open, true);
  assert.match(dialog()!.textContent!, /막힘/);
  assert.ok(found("시작하기"));
});
