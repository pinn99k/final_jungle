import { get } from "./client";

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

export const fetchBroadcast = (id: number) =>
  get<Broadcast>(`/broadcasts/${id}`);
