import { readInSameSession } from "../notification/sameSession";
import { tokenOf } from "./auth";
import { ApiError, get, put, readCsrfCookie, remove } from "./client";

/** 화면에 보이는 동의 문구의 버전. 문구를 바꾸면 서버의 OptionalInfoService와 함께 바꾼다. 다르면 서버가 받지 않는다. */
export const CONSENT_VERSION = "2026-12-31";

export type Gender = "FEMALE" | "MALE";

/** 동의한 사람에게만 받는 정보. 셋 다 비워 둘 수 있다. */
export type OptionalInfo = {
  /** 카테고리 이름. */
  interests: string[];
  birthYear: number | null;
  gender: Gender | null;
};

export type SavedOptionalInfo = OptionalInfo & { consentedAt: string };

export const NO_INFO: OptionalInfo = {
  interests: [],
  birthYear: null,
  gender: null,
};

/** 서버에 보낼 모양. 동의한 사람의 것만 만든다. */
export const agreedInfo = ({ interests, birthYear, gender }: OptionalInfo) => ({
  consent: CONSENT_VERSION,
  interests,
  birthYear,
  gender,
});

const PATH = "/auth/me/optional-info";

/** memberId의 것. 동의하지 않았으면 null. */
export async function fetchOptionalInfo(memberId: number, signal: AbortSignal) {
  const token = (await tokenOf(memberId))["X-XSRF-TOKEN"];
  return readInSameSession(
    token,
    readCsrfCookie,
    () => get<SavedOptionalInfo | null>(PATH, signal),
    () => new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
  );
}

export const saveOptionalInfo = async (memberId: number, info: OptionalInfo) =>
  put<null>(PATH, agreedInfo(info), await tokenOf(memberId));

/** 동의를 철회한다. 저장한 것이 모두 지워진다. */
export const withdrawOptionalInfo = async (memberId: number) =>
  remove<null>(PATH, await tokenOf(memberId));
