export class ApiError extends Error {
  readonly code: string;

  constructor(code: string, message: string) {
    super(message);
    this.code = code;
  }
}

type Envelope<T> =
  | { success: true; data: T }
  | { success: false; error: { code: string; message: string } };

// 모든 서버 호출은 이 함수를 지난다. 응답 형식은 docs/api/ 계약을 따른다.
export async function get<T>(path: string): Promise<T> {
  const response = await fetch(`/api${path}`, {
    signal: AbortSignal.timeout(10_000),
  });
  const isJson = response.headers.get("content-type")?.includes("json");
  if (!isJson) {
    throw new ApiError("BAD_RESPONSE", "서버 응답을 읽을 수 없어요.");
  }
  const body = (await response.json()) as Envelope<T>;
  if (!body.success) throw new ApiError(body.error.code, body.error.message);
  return body.data;
}
