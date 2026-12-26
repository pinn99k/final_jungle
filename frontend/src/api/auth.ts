import { ApiError, get } from "./client";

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
