import { useCallback, useEffect, useRef, useState } from "react";
import { type Chat, fetchChats } from "../api/chats";
import type { ApiError } from "../api/client";
import { type Live, useNews } from "../live/useLive";

/** 내가 썼지만 아직 올라간 것을 확인하지 못한 글. */
export type MyChat = {
  clientId: string;
  body: string;
  /** failed는 다시 보낼 수 있고, rejected는 다시 보내도 올라가지 않는다. */
  state: "sending" | "failed" | "rejected";
  code?: string;
};

type Rejection = { clientId: string; code: string };

// 이 시간 안에 다시 이어지면 저절로 보낸다. 더 늦으면 방송이 다음 이야기로 넘어갔을 수 있어 쓴 사람이 정한다.
const GIVE_UP_MS = 10_000;
// 오래 켜 둔 화면이 느려지지 않게 앞의 글은 버린다.
const KEEP = 200;

/** 채팅의 목록과 보내기. 그리는 일은 ChatArea가 한다. */
export function useChat(broadcastId: number, live: Live) {
  const [chats, setChats] = useState<Chat[]>([]);
  const [mine, setMine] = useState<MyChat[]>([]);
  const [error, setError] = useState<ApiError>();
  const [round, setRound] = useState(0);
  const timers = useRef(new Map<string, number>());

  const add = useCallback((arrived: Chat[]) => {
    setChats((before) => merge(before, arrived));
    const done = new Set(arrived.map(({ clientId }) => clientId));
    setMine((before) => before.filter(({ clientId }) => !done.has(clientId)));
  }, []);

  const change = useCallback((clientId: string, next: Partial<MyChat>) => {
    setMine((before) =>
      before.map((chat) =>
        chat.clientId === clientId ? { ...chat, ...next } : chat,
      ),
    );
  }, []);

  useNews<Chat>(live, "CHAT_MESSAGE", (chat) => add([chat]));
  useNews<Rejection>(live, "CHAT_REJECTED", ({ clientId, code }) =>
    change(clientId, {
      state: code === "INTERNAL_ERROR" ? "failed" : "rejected",
      code,
    }),
  );

  // 듣기 시작할 때마다 최근 글을 다시 읽어 끊긴 사이의 글을 채운다. 마지막 번호 뒤부터만 읽으면, 동시에 저장되어 늦게
  // 보이게 된 앞 번호의 글을 놓친다.
  useEffect(() => {
    let stale = false;
    fetchChats(broadcastId).then(
      (recent) => {
        if (stale) return;
        setError(undefined);
        add(recent);
      },
      (failure: ApiError) => {
        if (!stale) setError(failure);
      },
    );
    return () => {
      stale = true;
    };
  }, [broadcastId, live.listening, round, add]);

  const { listening, send } = live;
  const latest = useRef(mine);
  useEffect(() => {
    latest.current = mine;
  });
  useEffect(() => {
    if (listening === 0) return;
    // 닿았는지 모르는 글을 같은 번호로 다시 보낸다. 이미 저장된 글이면 서버가 새로 적지 않는다.
    for (const { clientId, body, state } of latest.current) {
      if (state === "sending") send("chat", { clientId, body });
    }
  }, [listening, send]);

  useEffect(() => {
    const running = timers.current;
    return () => running.forEach((timer) => clearTimeout(timer));
  }, []);

  const deliver = (clientId: string, body: string) => {
    clearTimeout(timers.current.get(clientId));
    timers.current.set(
      clientId,
      window.setTimeout(() => {
        timers.current.delete(clientId);
        setMine((before) =>
          before.map((chat) =>
            chat.clientId === clientId && chat.state === "sending"
              ? { ...chat, state: "failed" }
              : chat,
          ),
        );
      }, GIVE_UP_MS),
    );
    // 이어져 있지 않으면 보내지지 않는다. 다시 이어질 때 위에서 보낸다.
    send("chat", { clientId, body });
  };

  return {
    chats,
    mine,
    error,
    reload: () => setRound((value) => value + 1),
    write: (body: string) => {
      const clientId = crypto.randomUUID();
      setMine((before) => [...before, { clientId, body, state: "sending" }]);
      deliver(clientId, body);
    },
    retry: ({ clientId, body }: MyChat) => {
      change(clientId, { state: "sending", code: undefined });
      deliver(clientId, body);
    },
    discard: ({ clientId }: MyChat) =>
      setMine((before) => before.filter((chat) => chat.clientId !== clientId)),
  };
}

/** 두 번 온 글은 하나로 하고 번호 순서로 놓는다. */
function merge(before: Chat[], arrived: Chat[]) {
  const byId = new Map(before.map((chat) => [chat.id, chat]));
  for (const chat of arrived) byId.set(chat.id, chat);
  return [...byId.values()].sort((a, b) => a.id - b.id).slice(-KEEP);
}
