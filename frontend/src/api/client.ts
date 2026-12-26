/** 실패한 답. 화면은 message가 아니라 code를 보고 무엇을 할지 정한다. */
export class ApiError extends Error {
  readonly code: string;

  constructor(code: string, message: string) {
    super(message);
    this.code = code;
  }
}

type Envelope<T> =
  | { success: true; data: T; error: null }
  | { success: false; data: null; error: { code: string; message: string } };

const TIMEOUT_MS = 10_000;

export function get<T>(path: string) {
  return request<T>(path, {});
}

export function post<T>(
  path: string,
  body?: object,
  headers: Record<string, string> = {},
) {
  return request<T>(path, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...headers },
    body: body && JSON.stringify(body),
  });
}

/** 로그인만 JSON이 아니라 폼 형식으로 보낸다. */
export function postForm<T>(path: string, form: Record<string, string>) {
  return request<T>(path, { method: "POST", body: new URLSearchParams(form) });
}

/** 파일을 함께 보낸다. Content-Type은 브라우저가 붙인다. */
export function postFiles<T>(path: string, parts: FormData) {
  return request<T>(path, { method: "POST", body: parts });
}

/**
 * 바꾸는 요청과 웹소켓 연결에 함께 보내는 CSRF 토큰(docs/api.md 3장). 로그인과 로그아웃 때 바뀌므로 담아 두지 않고 보낼
 * 때마다 부른다.
 */
export async function csrfHeader(): Promise<Record<string, string>> {
  await ensureCsrfCookie();
  return { "X-XSRF-TOKEN": readCsrfCookie() ?? "" };
}

function readCsrfCookie() {
  return /(?:^|; )XSRF-TOKEN=([^;]+)/.exec(document.cookie)?.[1];
}

let firstVisit: Promise<unknown> | null = null;

/**
 * 쿠키가 없는 채로 여러 요청을 함께 보내면 답마다 다른 토큰이 오고 마지막 것만 남는다. 먼저 읽은 토큰이 틀린 값이 되지 않게,
 * 하나만 먼저 보내고 나머지는 기다린다.
 */
function ensureCsrfCookie() {
  if (readCsrfCookie()) return;
  firstVisit ??= fetch("/api/auth/me", {
    signal: AbortSignal.timeout(TIMEOUT_MS),
  })
    // 실패는 바로 뒤의 진짜 요청이 알린다.
    .catch(() => {})
    .finally(() => {
      firstVisit = null;
    });
  return firstVisit;
}

// 모든 서버 호출은 이 함수를 지난다. 답의 모양은 docs/api.md 2장을 따른다.
async function request<T>(path: string, init: RequestInit): Promise<T> {
  const csrf = await csrfHeader();
  const response = await fetch(`/api${path}`, {
    ...init,
    headers: init.method ? { ...init.headers, ...csrf } : init.headers,
    signal: AbortSignal.timeout(TIMEOUT_MS),
  }).catch(() => {
    throw new ApiError("NETWORK", "인터넷 연결을 확인해 주세요.");
  });
  const envelope = await readEnvelope<T>(response);
  if (!envelope.success) {
    throw new ApiError(envelope.error.code, envelope.error.message);
  }
  return envelope.data;
}

async function readEnvelope<T>(response: Response): Promise<Envelope<T>> {
  try {
    return (await response.json()) as Envelope<T>;
  } catch {
    throw new ApiError("BAD_RESPONSE", "잠시 뒤 다시 시도해 주세요.");
  }
}
