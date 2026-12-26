import { get, post } from "./client";

export type BroadcastStatus = "SCHEDULED" | "LIVE" | "ENDED";

export type Broadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  startedAt: string | null;
  /** 지금 틀 영상의 주소. 방송 중이 아니거나 영상이 없으면 null. */
  playbackUrl: string | null;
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

/** 내가 맡은 방송 하나. 쇼호스트는 진행하는 방송, 기업은 자기가 만든 방송이다. */
export type MyBroadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  /** 켜고 끄는 사람. 기업이 직접 켜는 방송이면 그 기업이다. */
  hostId: number;
  startedAt: string | null;
};

export const fetchMyBroadcasts = () => get<MyBroadcast[]>("/broadcasts/mine");

/** 방송을 맡길 수 있는 쇼호스트. */
export type Host = { id: number; nickname: string };

export const fetchHosts = () => get<Host[]>("/broadcasts/hosts");

/** hostId가 자기 번호이면 기업이 직접 켠다. productIds의 순서가 소개할 순서다. */
export const bookBroadcast = (booking: {
  title: string;
  hostId: number;
  productIds: number[];
}) => post<MyBroadcast>("/broadcasts", booking);

/**
 * 영상을 보낼 곳과 열쇠. 영상을 보내지 않는 서버이면 null. 열쇠를 아는 사람은 누구나 이 방송에 영상을 보낼 수
 * 있으므로 화면이나 로그에 남기지 않는다.
 */
export const openIngest = (id: number) =>
  post<{ endpoint: string; streamKey: string } | null>(
    `/broadcasts/${id}/ingest`,
  );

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
