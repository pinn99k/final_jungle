// 다른 사이트가 우리 쿠키로 요청하는 것을 막는 토큰 (docs/api/auth.md).
export const CSRF_HEADER = "X-XSRF-TOKEN";

/** 로그인과 로그아웃 때 값이 바뀌므로 저장해 두지 말고 보낼 때마다 부른다. */
export async function csrfToken() {
  // 처음 연 화면과 로그아웃한 뒤에는 쿠키가 없다. 401이어도 쿠키는 내려온다.
  if (!readCookie()) {
    await fetch("/api/auth/me", { signal: AbortSignal.timeout(10_000) }).catch(
      () => undefined,
    );
  }
  return readCookie() ?? "";
}

function readCookie() {
  return /(?:^|; )XSRF-TOKEN=([^;]+)/.exec(document.cookie)?.[1];
}
