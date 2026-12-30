import assert from "node:assert/strict";
import test from "node:test";
import { readMyOrdersWithGuard } from "./myOrdersGuard.ts";

class StubApiError extends Error {
  readonly code: string;

  constructor(code: string, message: string) {
    super(message);
    this.code = code;
  }
}

const createError = (code: "UNAUTHORIZED" | "FORBIDDEN", message: string) =>
  new StubApiError(code, message);

test("T-205-4 같은 구매자와 같은 세션 토큰이면 주문 목록을 반환한다", async () => {
  const expected = { orders: [{ id: 101 }], nextBefore: null };
  const page = await readMyOrdersWithGuard(
    1,
    {
      readToken: () => "token-a1",
      ensureToken: async () => "token-a1",
      fetchMe: async () => ({ id: 1 }),
      fetchPage: async () => expected,
      createError,
    },
    { expectedToken: "token-a1" },
  );

  assert.deepEqual(page, expected);
});

test("T-205-4 이미 다른 계정으로 바뀌었거나 로그아웃됐으면 주문 목록을 요청하지 않고 차단한다", async () => {
  let fetched = 0;

  await assert.rejects(
    readMyOrdersWithGuard(
      1,
      {
        readToken: () => "token-b",
        ensureToken: async () => "token-b",
        fetchMe: async () => ({ id: 2 }),
        fetchPage: async () => {
          fetched += 1;
          return { orders: [{ id: 202 }], nextBefore: null };
        },
        createError,
      },
      { expectedToken: "token-a1" },
    ),
    (error: unknown) =>
      error instanceof StubApiError && error.code === "FORBIDDEN",
  );

  await assert.rejects(
    readMyOrdersWithGuard(
      1,
      {
        readToken: () => undefined,
        ensureToken: async () => undefined,
        fetchMe: async () => null,
        fetchPage: async () => {
          fetched += 1;
          return { orders: [{ id: 203 }], nextBefore: null };
        },
        createError,
      },
      { expectedToken: "token-a1" },
    ),
    (error: unknown) =>
      error instanceof StubApiError && error.code === "UNAUTHORIZED",
  );

  assert.equal(fetched, 0);
});

test("T-205-4 A에서 B로 전환해 B 주문 응답이 지연되는 사이 A로 복귀해도 B의 주문을 반환하지 않는다", async () => {
  // 1) A의 세션(token-a1)으로 탭이 열려 있고 요청 전 확인을 통과한다.
  let currentToken: string | undefined = "token-a1";
  let currentMember: { id: number } | null = { id: 1 };

  let resolveDelayedOrders!: (value: {
    orders: { id: number }[];
    nextBefore: null;
  }) => void;
  const delayedOrders = new Promise<{
    orders: { id: number }[];
    nextBefore: null;
  }>((resolve) => {
    resolveDelayedOrders = resolve;
  });

  const pending = readMyOrdersWithGuard(
    1,
    {
      readToken: () => currentToken,
      ensureToken: async () => currentToken,
      fetchMe: async () => currentMember,
      fetchPage: async () => {
        // 2) 주문 조회 시점에 다른 탭이 B(token-b)로 전환돼 B의 주문 응답이 만들어진다.
        currentToken = "token-b";
        currentMember = { id: 2 };
        return delayedOrders;
      },
      createError,
    },
    { expectedToken: "token-a1" },
  );

  // fetchPage까지 진입하도록 마이크로태스크를 비운다.
  await Promise.resolve();
  await Promise.resolve();

  // 3) 지연된 B의 응답이 돌아오기 전에 다른 탭에서 다시 A(token-a2)로 로그인한다.
  //    이후 fetchMe()는 A(id=1)를 반환하지만 로그인으로 세션 토큰이 token-a2로 바뀌었다.
  currentToken = "token-a2";
  currentMember = { id: 1 };
  resolveDelayedOrders({ orders: [{ id: 999 }], nextBefore: null });

  await assert.rejects(
    pending,
    (error: unknown) =>
      error instanceof StubApiError && error.code === "FORBIDDEN",
  );
});

test("T-205-4 조회 도중 세션 변경으로 취소되면 지연된 다른 계정의 응답을 버린다", async () => {
  const controller = new AbortController();
  let resolveDelayedOrders!: (value: {
    orders: { id: number }[];
    nextBefore: null;
  }) => void;
  const delayedOrders = new Promise<{
    orders: { id: number }[];
    nextBefore: null;
  }>((resolve) => {
    resolveDelayedOrders = resolve;
  });

  const pending = readMyOrdersWithGuard(
    1,
    {
      readToken: () => "token-a1",
      ensureToken: async () => "token-a1",
      fetchMe: async () => ({ id: 1 }),
      fetchPage: async () => delayedOrders,
      createError,
    },
    { expectedToken: "token-a1", signal: controller.signal },
  );

  await Promise.resolve();
  await Promise.resolve();

  controller.abort();
  resolveDelayedOrders({ orders: [{ id: 888 }], nextBefore: null });

  await assert.rejects(
    pending,
    (error: unknown) => error instanceof Error && error.name === "AbortError",
  );
});

test("T-205-4 토큰이 바뀌지 않은 모의 환경에서도 응답 뒤 계정이 바뀌면 차단한다", async () => {
  let calls = 0;

  await assert.rejects(
    readMyOrdersWithGuard(
      1,
      {
        readToken: () => "token-a1",
        ensureToken: async () => "token-a1",
        fetchMe: async () => {
          calls += 1;
          return calls === 1 ? { id: 1 } : { id: 2 };
        },
        fetchPage: async () => ({ orders: [{ id: 777 }], nextBefore: null }),
        createError,
      },
      { expectedToken: "token-a1" },
    ),
    (error: unknown) =>
      error instanceof StubApiError && error.code === "FORBIDDEN",
  );
});
