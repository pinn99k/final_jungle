import { useCallback, useEffect, useMemo, useState } from "react";
import { fetchMe } from "../api/auth";
import { useMember } from "../auth/member";
import { type Chat, fetchChats } from "../api/chats";
import type { ApiError } from "../api/client";
import type { HostReply } from "../api/hostLines";
import { type Live, useNews } from "../live/useLive";

/** 입력칸에 있는 글. 올라간 것을 확인할 때까지 입력칸에 남는다. */
export type Draft = {
  /** 선택 전은 0, 체크하지 않은 채팅은 null 또는 undefined다. */
  questionProductId?: number | null;
  body: string;
  /** 보낸 적이 있으면 붙는 번호. 고치지 않고 다시 누르면 같은 번호로 가서, 이미 저장된 글이면 서버가 새로 적지 않는다. */
  clientId?: string;
  state: "writing" | "sending" | "failed";
  /** 서버가 올리지 않은 까닭. */
  code?: string;
  /** 도배라서 쉬는 동안에만 있다. 그동안 고쳐 쓸 수는 있지만 보낼 수 없다. */
  rest?: { until: number; seconds: number; warning: Warning | null };
};

/** 도배해서 받은 경고. limit번을 넘기면 다음 시간만큼 쉬고, 다음 시간이 없으면 방송이 끝날 때까지 못 쓴다. */
export type Warning = {
  count: number;
  limit: number;
  nextRestSeconds: number | null;
};

type Acceptance = { clientId: string; chat: Chat };
type Rejection = {
  clientId: string;
  code: string;
  retryAfterSeconds: number | null;
  warning: Warning | null;
};

const EMPTY: Draft = { body: "", state: "writing" };
// 웹소켓은 보낸 글이 닿았는지 알려 주지 않는다. 이 시간 안에 올라갔다는 답이 없으면 전송되지 않은 것으로 본다.
const GIVE_UP_MS = 3_000;
// 오래 켜 둔 화면이 느려지지 않게 앞의 글은 버린다.
const KEEP = 200;
const NONE: HostReply[] = [];

/**
 * 채팅의 목록과 보내기. 그리는 일은 ChatArea가 한다.
 * @param answered 이 화면을 열기 전에 AI가 한 답
 */
export function useChat(
  broadcastId: number,
  live: Live,
  answered: HostReply[] = NONE,
) {
  const memberId = useMember()?.id;
  const [chats, setChats] = useState<ReadChat[]>([]);
  const [replies, setReplies] = useState<HostReply[]>([]);
  const [draft, setDraft] = useState(EMPTY);
  const [banned, setBanned] = useState(false);
  const [error, setError] = useState<ApiError>();
  const [round, setRound] = useState(0);

  const add = useCallback(
    (arrived: (Chat & { clientId?: string | null })[]) =>
      setChats((before) =>
        merge(
          before,
          arrived.map(
            ({
              id,
              body,
              nickname,
              offsetMs,
              questionProductId,
              clientId,
            }) => ({
              id,
              body,
              nickname,
              offsetMs,
              questionProductId,
              ...(clientId && memberId ? { mine: memberId } : {}),
            }),
          ),
        ),
      ),
    [memberId],
  );
  /** 올라간 글이 입력칸의 글이면 입력칸을 비운다. 같은 사람이 연 다른 창의 글이면 그대로 둔다. */
  const settle = useCallback(
    (accepted: (string | null)[]) =>
      setDraft((now) =>
        now.clientId && accepted.includes(now.clientId) ? EMPTY : now,
      ),
    [],
  );

  useNews<{ chats: Chat[] }>(live, "CHAT_MESSAGES", ({ chats }) => add(chats));
  useNews<HostReply>(live, "HOST_REPLY", (reply) =>
    setReplies((before) =>
      [...before.filter(({ id }) => id !== reply.id), reply].slice(-KEEP),
    ),
  );
  useNews<Acceptance>(live, "CHAT_ACCEPTED", ({ clientId, chat }) => {
    // 다시 눌러 확인한 글은 모두에게 다시 가지 않는다. 답에 담긴 글을 넣지 않으면 쓴 사람만 못 볼 수 있다.
    add([{ ...chat, clientId }]);
    settle([clientId]);
  });
  useNews<Rejection>(
    live,
    "CHAT_REJECTED",
    ({ clientId, code, retryAfterSeconds: seconds, warning }) => {
      // 금지는 사람에게 걸린다. 같은 사람이 연 다른 창에서도 쓰는 칸을 닫는다.
      if (code === "CHAT_BANNED") setBanned(true);
      setDraft((now) =>
        now.clientId === clientId
          ? // 욕설은 고쳐 쓰게 두지 않고 입력칸을 비운다.
            {
              ...now,
              body: code === "PROFANITY" ? "" : now.body,
              state: "failed",
              code,
              rest: seconds
                ? { until: Date.now() + seconds * 1_000, seconds, warning }
                : undefined,
            }
          : now,
      );
    },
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
        settle(recent.map(({ clientId }) => clientId));
      },
      (failure: ApiError) => {
        if (!stale) setError(failure);
      },
    );
    return () => {
      stale = true;
    };
  }, [broadcastId, live.listening, round, add, settle]);

  const { state: draftState, clientId: draftId } = draft;
  useEffect(() => {
    if (draftState !== "sending") return;
    const timer = setTimeout(() => {
      setDraft((now) => ({ ...now, state: "failed" }));
      // 로그인이 풀린 뒤에 보낸 글에는 서버가 답하지 않고 연결을 끊는다. 까닭을 알려 주지 않으면 다시 누르기만 한다.
      void fetchMe().then(
        (me) => {
          if (me !== null) return;
          setDraft((now) =>
            now.clientId === draftId && now.state === "failed"
              ? { ...now, code: "UNAUTHORIZED" }
              : now,
          );
        },
        (failure: unknown) =>
          console.warn("로그인한 사람을 확인하지 못했어요.", failure),
      );
    }, GIVE_UP_MS);
    return () => clearTimeout(timer);
  }, [draftState, draftId]);

  // 남은 시간을 1초마다 줄이고, 다 되면 저절로 푼다.
  const until = draft.rest?.until;
  useEffect(() => {
    if (until === undefined) return;
    const timer = setInterval(() => {
      const seconds = Math.ceil((until - Date.now()) / 1_000);
      setDraft((now) =>
        seconds > 0
          ? { ...now, rest: now.rest && { ...now.rest, seconds } }
          : {
              body: now.body,
              clientId: now.clientId,
              questionProductId: now.questionProductId,
              state: "writing",
            },
      );
    }, 1_000);
    return () => clearInterval(timer);
  }, [until]);

  const allReplies = useMemo(
    () => [
      ...answered.filter(({ id }) => replies.every((reply) => reply.id !== id)),
      ...replies,
    ],
    [answered, replies],
  );

  return {
    chats,
    replies: allReplies,
    draft,
    banned,
    error,
    reload: () => setRound((value) => value + 1),
    write: (body: string, questionProductId = draft.questionProductId) =>
      setDraft((now) =>
        now.rest
          ? { ...now, body, questionProductId, clientId: undefined }
          : { body, questionProductId, state: "writing" },
      ),
    submit: () => {
      const clientId = draft.clientId ?? crypto.randomUUID();
      if (draft.questionProductId === 0) return;
      const sent = live.send("chat", {
        clientId,
        body: draft.body.trim(),
        ...(draft.questionProductId
          ? { question: true, questionProductId: draft.questionProductId }
          : {}),
      });
      setDraft({
        body: draft.body,
        questionProductId: draft.questionProductId,
        clientId,
        state: sent ? "sending" : "failed",
      });
    },
  };
}

/** 두 번 온 글은 하나로 하고 번호 순서로 놓는다. */
type ReadChat = Chat & { mine?: number };
function merge(before: ReadChat[], arrived: ReadChat[]) {
  const byId = new Map(before.map((chat) => [chat.id, chat]));
  for (const chat of arrived)
    byId.set(chat.id, { ...byId.get(chat.id), ...chat });
  return [...byId.values()].sort((a, b) => a.id - b.id).slice(-KEEP);
}
