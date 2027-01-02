/** 실패한 답. 화면은 message가 아니라 code를 보고 무엇을 할지 정한다. */
export class ApiError extends Error {
  readonly code: string;
  /** 서버의 답이 실패일 때의 HTTP 상태. 답을 받지 못했거나 화면이 만든 오류면 없다. */
  readonly status?: number;

  constructor(code: string, message: string, status?: number) {
    super(message);
    this.code = code;
    this.status = status;
  }
}

type Envelope<T> =
  | { success: true; data: T; error: null }
  | { success: false; data: null; error: { code: string; message: string } };

const TIMEOUT_MS = 10_000;
/** 느린 휴대폰 인터넷에서 사진 열 장이 다 올라가는 시간. */
const FILES_TIMEOUT_MS = 60_000;
/**
 * 서버가 토스의 답을 기다렸다가 답하는 요청. 서버는 토스를 55초까지 기다리고 로드밸런서는 60초에 끊으므로, 그보다 길어야 화면이
 * 먼저 끊지 않는다.
 */
export const PAYMENT_TIMEOUT_MS = 65_000;

export function get<T>(path: string, signal?: AbortSignal) {
  return request<T>(
    path,
    signal
      ? { signal: AbortSignal.any([AbortSignal.timeout(TIMEOUT_MS), signal]) }
      : {},
  );
}

export function post<T>(
  path: string,
  body?: object,
  headers: Record<string, string> = {},
  /** timeoutMs를 주지 않으면 다른 요청과 같다. */
  {
    keepalive,
    timeoutMs,
    signal,
  }: { keepalive?: boolean; timeoutMs?: number; signal?: AbortSignal } = {},
) {
  return request<T>(path, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...headers },
    body: body && JSON.stringify(body),
    keepalive,
    signal: signal ?? AbortSignal.timeout(timeoutMs ?? TIMEOUT_MS),
  });
}

export function postAudio<T>(
  path: string,
  body: Blob,
  headers: Record<string, string>,
  signal: AbortSignal,
) {
  return request<T>(path, {
    method: "POST",
    headers: { "Content-Type": "application/octet-stream", ...headers },
    body,
    signal: AbortSignal.any([AbortSignal.timeout(45_000), signal]),
  });
}

export function patch<T>(
  path: string,
  body: object,
  headers: Record<string, string>,
) {
  return request<T>(path, {
    method: "PATCH",
    headers: { "Content-Type": "application/json", ...headers },
    body: JSON.stringify(body),
  });
}

export function put<T>(
  path: string,
  body?: object,
  headers: Record<string, string> = {},
) {
  return request<T>(path, {
    method: "PUT",
    headers: { "Content-Type": "application/json", ...headers },
    body: body && JSON.stringify(body),
  });
}

export function remove<T>(path: string, headers?: Record<string, string>) {
  return request<T>(path, { method: "DELETE", headers });
}

/** 로그인만 JSON이 아니라 폼 형식으로 보낸다. */
export function postForm<T>(path: string, form: Record<string, string>) {
  return request<T>(path, { method: "POST", body: new URLSearchParams(form) });
}

export function putFiles<T>(path: string, parts: FormData) {
  return request<T>(path, {
    method: "PUT",
    body: parts,
    signal: AbortSignal.timeout(FILES_TIMEOUT_MS),
  });
}

/** 파일을 함께 보낸다. Content-Type은 브라우저가 붙인다. */
export function postFiles<T>(
  path: string,
  parts: FormData,
  headers: Record<string, string> = {},
  signal = AbortSignal.timeout(FILES_TIMEOUT_MS),
) {
  return request<T>(path, {
    method: "POST",
    headers,
    body: parts,
    signal,
  });
}

/**
 * 바꾸는 요청과 웹소켓 연결에 함께 보내는 CSRF 토큰(docs/api.md 3장). 로그인과 로그아웃 때 바뀌므로 담아 두지 않고 보낼
 * 때마다 부른다.
 */
export async function csrfHeader(): Promise<Record<string, string>> {
  if (!readCsrfCookie()) {
    // 화면을 열 때는 웹소켓이 조회보다 먼저 여기에 온다. 곧바로 나갈 조회가 있으면 따로 부르지 않고 그 답의 쿠키를 쓴다.
    await Promise.resolve();
    // 실패는 바로 뒤의 진짜 요청이 알린다.
    await (firstVisit ?? send("/auth/me")).catch(() => {});
  }
  return { "X-XSRF-TOKEN": readCsrfCookie() ?? "" };
}

export function readCsrfCookie() {
  if (typeof document === "undefined") return undefined;
  return /(?:^|; )XSRF-TOKEN=([^;]+)/.exec(document.cookie)?.[1];
}

let firstVisit: Promise<Response> | null = null;

/**
 * 쿠키가 없는 채로 여러 요청을 함께 보내면 답마다 다른 토큰이 오고 마지막 것만 남는다. 먼저 읽은 토큰이 틀린 값이 되지 않게,
 * 하나만 먼저 보내고 나머지는 그 답을 기다린다. 쿠키는 어떤 답에도 담겨 온다.
 */
async function send(path: string, init: RequestInit = {}) {
  const go = () =>
    fetch(`/api${path}`, {
      signal: AbortSignal.timeout(TIMEOUT_MS),
      ...init,
    });
  if (readCsrfCookie()) return go();
  if (firstVisit) {
    await firstVisit.catch(() => {});
    return go();
  }
  firstVisit = go();
  try {
    return await firstVisit;
  } finally {
    firstVisit = null;
  }
}

// 모든 서버 호출은 이 함수를 지난다. 답의 모양은 docs/api.md 2장을 따른다.
async function request<T>(path: string, init: RequestInit): Promise<T> {
  const headers = init.method
    ? { ...(await csrfHeader()), ...init.headers }
    : init.headers;
  const response = await send(path, { ...init, headers }).catch((error) => {
    const isExternalAbort =
      init.signal?.aborted &&
      !(
        init.signal.reason instanceof DOMException &&
        init.signal.reason.name === "TimeoutError"
      );
    if (isExternalAbort) throw error;
    throw new ApiError("NETWORK", "인터넷 연결을 확인해 주세요.");
  });
  const envelope = await readEnvelope<T>(response);
  if (!envelope.success) {
    const { code, message } = envelope.error;
    throw new ApiError(code, message, response.status);
  }
  return envelope.data;
}

async function readEnvelope<T>(response: Response): Promise<Envelope<T>> {
  const body: unknown = await response.json().catch(() => null);
  if (!isEnvelope<T>(body)) {
    const message = "잠시 뒤 다시 시도해 주세요.";
    throw new ApiError("BAD_RESPONSE", message, response.status);
  }
  return body;
}

/** 서버가 우리 코드에 닿기 전에 실패하면 봉투가 아닌 HTML이나 Spring의 기본 오류 JSON이 온다. */
function isEnvelope<T>(body: unknown): body is Envelope<T> {
  const { success, error } = (body ?? {}) as Partial<Envelope<T>>;
  if (success) return true;
  return typeof error?.code === "string" && typeof error.message === "string";
}
