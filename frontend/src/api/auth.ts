import { ApiError, get, post, postForm } from "./client";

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
