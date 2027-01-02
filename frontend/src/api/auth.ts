import { notifySessionChanged, notifyWithdrawn } from "../auth/sessionSync";
import { ApiError, csrfHeader, get, post, postForm, put } from "./client";
import type { agreedInfo } from "./optionalInfo";

export type Role = "BUYER" | "SHOWHOST" | "COMPANY" | "ADMIN";

export type Member = {
  id: number;
  /** 임시 계정(#485)은 이메일이 없다. */
  email: string | null;
  nickname: string;
  role: Role;
  /** 임시 계정이 사라지는 때. 보통 회원은 null이다. 이 칸이 생기기 전의 서버는 보내지 않는다. */
  expiresAt?: string | null;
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

/** 화면에 보이는 이용약관의 버전. 약관을 바꾸면 서버의 SignupService와 함께 바꾼다. 다르면 서버가 받지 않는다. */
export const TERMS_VERSION = "2027-01-01";

/** 가입만 한다. 로그인은 따로 부른다. */
export function signup(form: {
  email: string;
  password: string;
  nickname: string;
  /** 선택 정보를 모으는 데 동의하지 않았으면 null. */
  optionalInfo: ReturnType<typeof agreedInfo> | null;
  termsVersion: string;
  over14: boolean;
}) {
  return post<null>("/auth/signup", form);
}

/**
 * 가입 없이 써 보는 임시 계정을 만들고 이 브라우저를 로그인시킨다. 부른 쪽은 화면을 새로 연다.
 *
 * <p>다른 탭에서 이미 로그인했으면 만들지 않고 끝난다. 답을 받지 못했으면 만들어졌는지 물어보고, 만들어졌으면 끝난다.
 */
export async function startGuest(form: {
  termsVersion: string;
  over14: boolean;
}) {
  try {
    await post<Member>("/auth/guest", form);
  } catch (error) {
    const code = error instanceof ApiError ? error.code : undefined;
    // 그 탭이 이미 다른 탭에 알렸다.
    if (code === "INVALID_STATE") return;
    // FORBIDDEN은 그사이 다른 탭의 로그인으로 CSRF 토큰이 바뀐 것일 수 있다.
    if (!isUnanswered(error) && code !== "FORBIDDEN") throw error;
    const me = await fetchMe().catch((failure: unknown) => {
      console.warn("만들어졌는지 확인하지 못했어요.", failure);
      return null;
    });
    if (!me) throw error;
  }
  notifySessionChanged();
}

/** memberId로 로그인해 있을 때만 바꾼다. 다른 기기에도 바로 새 이름이 보인다. */
export const changeNickname = async (memberId: number, nickname: string) =>
  put<null>("/auth/me/nickname", { nickname }, await tokenOf(memberId));

/** memberId로 로그인해 있을 때만 바꾼다. 이 브라우저를 뺀 나머지 로그인은 풀린다. */
export const changePassword = async (
  memberId: number,
  passwords: { currentPassword: string; newPassword: string },
) => put<null>("/auth/me/password", passwords, await tokenOf(memberId));

/**
 * memberId로 로그인해 있을 때만 탈퇴한다. 모든 기기의 로그인이 풀린다.
 *
 * <p>보냈는데 답을 받지 못하면 실패라고 말하지 않고 아직 로그인해 있는지 물어본다. 로그인이 없으면 "unknown"을 준다. 탈퇴됐을 수 있지만
 * 증거는 아니다.
 */
export async function withdraw(
  memberId: number,
  /** 임시 계정은 비밀번호가 없어 보내지 않는다. */
  password?: string,
) {
  const token = await tokenOf(memberId);
  let result: "done" | "unknown" = "done";
  try {
    await post<null>("/auth/me/withdrawal", { password }, token);
  } catch (error) {
    if (!isUnanswered(error)) throw error;
    const me = await fetchMe().catch(() => {
      throw new ApiError(
        "WITHDRAWAL_UNCONFIRMED",
        "탈퇴가 됐는지 확인하지 못했어요. 됐을 수도 있어요. 잠시 뒤 새로 고쳐 확인해 주세요.",
      );
    });
    if (me?.id === memberId) {
      throw new ApiError(
        "WITHDRAWAL_NOT_DONE",
        "아직 탈퇴되지 않았어요. 다시 해 주세요.",
      );
    }
    result = "unknown";
  }
  announceWithdrawal();
  return result;
}

/** 서버가 했는지 알 수 없는 실패. */
export const isUnanswered = (error: unknown) =>
  error instanceof ApiError &&
  (error.code === "NETWORK" || error.code === "BAD_RESPONSE");

/** 다른 탭이 앞사람을 더 보이지 않게 한다. */
export function announceWithdrawal() {
  notifySessionChanged();
  notifyWithdrawn();
}

export async function logout() {
  const result = await post<null>("/auth/logout");
  notifySessionChanged();
  return result;
}

/**
 * 다른 탭에서 로그인한 사람이 바뀌어도 이 탭은 모르고, 서버는 지금 로그인한 사람의 것으로 받는다. 그래서 보내기 직전에
 * 누구인지 묻는다. 물은 뒤에 바뀌어도 걸리게, 로그인하면 바뀌는 토큰을 묻기 전에 받아 그것으로 보낸다.
 *
 * @param memberId 이 화면이 아는 사람. 로그인하지 않은 화면이면 null이고, 그사이 누가 로그인했으면 보내지 않는다. 아직 확인하는 중이라
 *     모르면 undefined이고, 로그인했는지만 본다
 */
export async function tokenOf(memberId: number | null | undefined) {
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me === null) throw new ApiError("UNAUTHORIZED", "로그인이 풀렸어요.");
  if (memberId !== undefined && me.id !== memberId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return token;
}
