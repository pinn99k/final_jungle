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

// 모든 서버 호출은 이 함수를 지난다. 답의 모양은 docs/api.md 2장을 따른다.
async function request<T>(path: string, init: RequestInit): Promise<T> {
  const response = await fetch(`/api${path}`, {
    ...init,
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
