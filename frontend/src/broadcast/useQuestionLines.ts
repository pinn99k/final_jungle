import { useMemo, useRef, useState } from "react";
import type { Chat } from "../api/chats";
import { type Live, useNews } from "../live/useLive";

export type SellerAnswer = {
  id: number;
  productId: number;
  question: string;
  answer: string;
  afterChatId: number;
};

type Row = Chat & { mine?: number };
type AtChat = SellerAnswer & { arrival: number };

/** 원래 질문이 최근 글에서 밀려나거나 AI로 전달된 경우에도 답변 시점에 문답을 함께 보여 준다. */
export function useQuestionLines(live: Live, chats: Row[]) {
  const received = useRef(new Set<number>());
  const [answers, setAnswers] = useState<AtChat[]>([]);
  useNews<SellerAnswer>(live, "LIVE_QUESTION_ANSWERED", (entry) => {
    if (received.current.has(entry.id)) return;
    received.current.add(entry.id);
    const arrival = received.current.size;
    setAnswers((prev) => [...prev, { ...entry, arrival }].slice(-50));
  });
  const lines = useMemo(() => {
    const lines: (Row | AtChat)[] = [];
    // 중복 판정과 새 글 수는 도착 순서를, 채팅 사이의 위치는 서버에서 받은 번호를 따른다.
    const ordered = [...answers].sort(
      (a, b) => a.afterChatId - b.afterChatId || a.arrival - b.arrival,
    );
    let index = 0;
    for (const chat of chats) {
      while (index < ordered.length && ordered[index].afterChatId < chat.id)
        lines.push(ordered[index++]);
      lines.push(chat);
    }
    return lines.concat(ordered.slice(index));
  }, [chats, answers]);
  return { lines, latestAnswer: answers.at(-1)?.arrival ?? 0 };
}
