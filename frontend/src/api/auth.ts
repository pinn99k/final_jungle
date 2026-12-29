import { ApiError, csrfHeader, get, post, postForm } from "./client";

export type Role = "BUYER" | "SHOWHOST" | "COMPANY" | "ADMIN";

export type Member = {
  id: number;
  email: string;
  nickname: string;
  role: Role;
};

/** 로그인하지 않았으면 null. */
export async function fetchMe() {
  try {
    return await get<Member>("/auth/me");
  } catch (error) {
    if (error instanceof ApiError && error.code === "UNAUTHORIZED") return null;
    throw error;
  }
}

export function login(email: string, password: string) {
  return postForm<Member>("/auth/login", { email, password });
}

/** 가입만 한다. 로그인은 따로 부른다. */
export function signup(form: {
  email: string;
  password: string;
  nickname: string;
}) {
  return post<null>("/auth/signup", form);
}

export function logout() {
  return post<null>("/auth/logout");
}

/**
 * 다른 탭에서 로그인한 사람이 바뀌어도 이 탭은 모르고, 서버는 지금 로그인한 사람의 것으로 받는다. 그래서 보내기 직전에
 * 누구인지 묻는다. 물은 뒤에 바뀌어도 걸리게, 로그인하면 바뀌는 토큰을 묻기 전에 받아 그것으로 보낸다.
 *
 * @param memberId 이 화면이 아는 사람. 로그인하지 않은 화면이면 null이고, 그사이 누가 로그인했으면 보내지 않는다
 */
export async function tokenOf(memberId: number | null) {
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me === null) throw new ApiError("UNAUTHORIZED", "로그인이 풀렸어요.");
  if (me.id !== memberId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return token;
}
