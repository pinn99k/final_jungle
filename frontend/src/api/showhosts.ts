import { fetchMe } from "./auth";
import { ApiError, csrfHeader, get, put } from "./client";

export type Introduction = {
  career: string | null;
  videoUrl: string | null;
  version: number;
};

export type HostSummary = {
  id: number;
  nickname: string;
  broadcastCount: number;
  recordedCount: number;
  averageVisitors: number | null;
  averageSales: number | null;
};

export type HostDetail = HostSummary &
  Omit<Introduction, "version"> & {
    hasPublicProfile: boolean;
  };

export const fetchIntroduction = (signal: AbortSignal) =>
  get<Introduction>("/showhosts/me", signal);
export const findShowhosts = (name: string, signal: AbortSignal) =>
  get<HostSummary[]>("/showhosts?name=" + encodeURIComponent(name), signal);
export const fetchShowhost = (id: number, signal: AbortSignal) =>
  get<HostDetail>("/showhosts/" + id, signal);

export async function saveIntroduction(memberId: number, draft: Introduction) {
  // 지원하기와 같이 계정 확인 직후 로그인한 사람이 바뀌어도 이전 토큰으로만 저장한다.
  const token = await csrfHeader();
  const member = await fetchMe();
  if (member?.id !== memberId || member.role !== "SHOWHOST")
    throw new ApiError(
      "FORBIDDEN",
      "계정이 바뀌었어요. 새로고침하고 다시 확인해 주세요.",
    );
  return put<Introduction>("/showhosts/me", draft, token);
}
