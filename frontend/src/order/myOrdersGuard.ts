export type OrderSessionDeps<T> = {
  readToken: () => string | undefined;
  ensureToken: () => Promise<string | undefined>;
  fetchMe: (signal?: AbortSignal) => Promise<{ id: number } | null>;
  fetchPage: (signal?: AbortSignal) => Promise<T>;
  createError: (code: "UNAUTHORIZED" | "FORBIDDEN", message: string) => Error;
};

export type ReadMyOrdersOptions = {
  expectedToken?: string;
  signal?: AbortSignal;
};

/**
 * 내 주문 목록을 읽는 전·후에 구매자와 세션 토큰(XSRF-TOKEN)이 바뀌지 않았는지 확인한다.
 * 다른 탭에서 A -> B -> A로 전환되는 사이 B의 응답이 지연 도착해도 토큰 변경으로 차단한다(R-002, R-807).
 */
export async function readMyOrdersWithGuard<T>(
  buyerId: number,
  deps: OrderSessionDeps<T>,
  options: ReadMyOrdersOptions = {},
): Promise<T> {
  const { expectedToken, signal } = options;

  const throwIfAborted = () => {
    if (signal?.aborted) {
      throw signal.reason instanceof Error
        ? signal.reason
        : new DOMException("조회 취소", "AbortError");
    }
  };

  const checkBuyer = async () => {
    const me = await deps.fetchMe(signal);
    throwIfAborted();
    if (me === null) {
      throw deps.createError("UNAUTHORIZED", "로그인이 풀렸어요.");
    }
    if (me.id !== buyerId) {
      throw deps.createError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
    }
  };

  const assertToken = (baseline: string) => {
    if (deps.readToken() !== baseline) {
      throw deps.createError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
    }
  };

  throwIfAborted();
  const baseline =
    expectedToken ?? (deps.readToken() || (await deps.ensureToken()));
  throwIfAborted();

  // 요청 전에 먼저 구매자를 확인해 이미 바뀐 계정으로 목록 요청이 나가지 않게 한다.
  await checkBuyer();
  if (!baseline) {
    throw deps.createError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  assertToken(baseline);

  const page = await deps.fetchPage(signal);
  throwIfAborted();

  // 조회 도중 다른 탭에서 세션이 바뀌었다가 돌아온 경우(A -> B -> A)를 토큰 대조로 차단한다.
  assertToken(baseline);
  await checkBuyer();
  assertToken(baseline);
  return page;
}
