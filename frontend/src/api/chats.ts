import { get } from "./client";

export type Chat = {
  id: number;
  /** 쓴 사람의 화면이 붙인 번호. 내 글이 올라간 것을 이것으로 안다. */
  clientId: string;
  nickname: string;
  body: string;
  offsetMs: number;
};

/** 최근 50개. 오래된 글이 앞에 온다. */
export const fetchChats = (broadcastId: number) =>
  get<Chat[]>(`/broadcasts/${broadcastId}/chats`);
