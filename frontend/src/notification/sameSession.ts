/**
 * 읽기 전후에 세션 토큰이 token 그대로일 때만 답을 돌려준다. token이 누구의 것인지는 부르기 전에 확인해 둔다. 토큰은 로그인과
 * 로그아웃 때마다 바뀌므로, 같으면 그 사람 그대로다. 묻는 요청이 늘지 않아 자주 읽는 것에 쓴다.
 */
export async function readInSameSession<T>(
  token: string,
  readToken: () => string | undefined,
  read: () => Promise<T>,
  createError: () => Error,
): Promise<T> {
  if (readToken() !== token) throw createError();
  const answer = await read();
  if (readToken() !== token) throw createError();
  return answer;
}
