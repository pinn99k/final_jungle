import { get, remove, put } from "./client";

export type Likes = {
  count: number;
  /** 내가 눌렀는가. 로그인하지 않았으면 늘 false. */
  mine: boolean;
};

const path = (broadcastId: number) => `/broadcasts/${broadcastId}/like`;

export const fetchLikes = (broadcastId: number) =>
  get<Likes>(path(broadcastId));

/** 이미 누른 것을 다시 보내도 수는 그대로다. */
export const like = (broadcastId: number) => put<null>(path(broadcastId));

export const cancelLike = (broadcastId: number) =>
  remove<null>(path(broadcastId));
