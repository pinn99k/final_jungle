import { get } from "./client";

export type Chat = {
  id: number;
  nickname: string;
  body: string;
  offsetMs: number;
  questionProductId?: number;
};

/** clientId는 쓴 사람의 화면이 붙인 번호이고 내 글에만 있다. 끊긴 사이에 내 글이 올라갔는지 이것으로 안다. */
export type RecentChat = Chat & { clientId: string | null };

/** 최근 50개. 오래된 글이 앞에 온다. */
export const fetchChats = (broadcastId: number) =>
  get<RecentChat[]>(`/broadcasts/${broadcastId}/chats`);
