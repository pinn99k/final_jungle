import { get, post } from "./client";

export type BroadcastStatus = "SCHEDULED" | "LIVE" | "ENDED";

export type Broadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  startedAt: string | null;
};

/** 첫 화면의 방송 하나. product는 지금 소개하는 상품이고, 담은 상품이 없으면 null. */
export type LiveBroadcast = {
  id: number;
  title: string;
  hostNickname: string;
  startedAt: string;
  product: { name: string; imageUrl: string; price: number } | null;
};

export const fetchLiveBroadcasts = () => get<LiveBroadcast[]>("/broadcasts");

/** 내가 맡은 방송 하나. 쇼호스트는 진행하는 방송, 기업은 맡긴 방송이다. */
export type MyBroadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  scheduledAt: string;
  startedAt: string | null;
};

export const fetchMyBroadcasts = () => get<MyBroadcast[]>("/broadcasts/mine");

export const startBroadcast = (id: number) =>
  post<{ status: BroadcastStatus; startedAt: string }>(
    `/broadcasts/${id}/start`,
  );

export const endBroadcast = (id: number) =>
  post<{ status: BroadcastStatus; endedAt: string; endReason: string }>(
    `/broadcasts/${id}/end`,
  );

export const fetchBroadcast = (id: number) =>
  get<Broadcast>(`/broadcasts/${id}`);
