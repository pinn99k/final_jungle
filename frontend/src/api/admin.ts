import type { EndReason } from "./broadcasts";
import { get, post } from "./client";

/** 운영 화면의 끝난 방송 하나. endNote는 운영자가 끝낸 방송이 아니면 null. */
export type EndedBroadcast = {
  id: number;
  title: string;
  endedAt: string;
  endReason: EndReason;
  endNote: string | null;
};

export const fetchEndedBroadcasts = () =>
  get<EndedBroadcast[]>("/admin/broadcasts/ended");

/** endedNow가 false이면 이미 끝난 방송이라 note가 저장되지 않았다. */
export const endByOperator = (id: number, note: string) =>
  post<{ endedNow: boolean }>(`/admin/broadcasts/${id}/end`, { note });
