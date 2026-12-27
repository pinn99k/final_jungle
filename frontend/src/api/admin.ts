import type { EndReason } from "./broadcasts";
import { type ApiError, get, post } from "./client";

/**
 * 운영 화면의 끝난 방송 하나. endNote는 운영자가 끝낸 방송이 아니면 null.
 * matchedWord와 spokenAt은 욕설로 끝난 방송이 아니면 null.
 */
export type EndedBroadcast = {
  id: number;
  title: string;
  endedAt: string;
  endReason: EndReason;
  endNote: string | null;
  matchedWord: string | null;
  spokenAt: string | null;
};

/** 볼 수 없는 사람이면 목록 대신 그 까닭이 온다. */
export type EndedBroadcasts = EndedBroadcast[] | "UNAUTHORIZED" | "FORBIDDEN";

/** 까닭을 오류로 던지지 않는다. 앞서 읽은 이유가 남아 있다가 다음 요청이 연결 문제로 실패할 때 다시 보이기 때문이다. */
export const fetchEndedBroadcasts = () =>
  get<EndedBroadcast[]>("/admin/broadcasts/ended").catch(
    (error: ApiError): EndedBroadcasts => {
      if (error.code === "UNAUTHORIZED" || error.code === "FORBIDDEN") {
        return error.code;
      }
      throw error;
    },
  );

/** endedNow가 false이면 이미 끝난 방송이라 이번에 보낸 note는 저장되지 않았다. */
export const endByOperator = (id: number, note: string) =>
  post<{ endedNow: boolean; endReason: EndReason }>(
    `/admin/broadcasts/${id}/end`,
    { note },
  );
