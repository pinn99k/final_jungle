import { notifySessionChanged } from "../auth/sessionSync";
import { ApiError, get, post, postForm } from "./client";

export type Role = "BUYER" | "SHOWHOST" | "COMPANY" | "ADMIN";

export type Member = {
  id: number;
  email: string;
  nickname: string;
  role: Role;
};

/** 로그인하지 않았으면 null. */
export async function fetchMe(signal?: AbortSignal) {
  try {
    return await get<Member>("/auth/me", signal);
  } catch (error) {
    if (error instanceof ApiError && error.code === "UNAUTHORIZED") return null;
    throw error;
  }
}

export async function login(email: string, password: string) {
  const member = await postForm<Member>("/auth/login", { email, password });
  notifySessionChanged();
  return member;
}

/** 가입만 한다. 로그인은 따로 부른다. */
export function signup(form: {
  email: string;
  password: string;
  nickname: string;
}) {
  return post<null>("/auth/signup", form);
}

export async function logout() {
  const result = await post<null>("/auth/logout");
  notifySessionChanged();
  return result;
}
