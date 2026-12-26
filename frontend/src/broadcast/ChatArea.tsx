import type { FC } from "react";
import type { Broadcast } from "../api/broadcasts";
import type { Live } from "../live/useLive";
import { Todo } from "../ui/parts";

type Props = { broadcast: Broadcast; live: Live };

/** 채팅 자리. */
export const ChatArea: FC<Props> = () => (
  <section aria-label="채팅">
    <Todo flow="플로우 5. 채팅하기">채팅 목록, 쓰는 칸, 좋아요</Todo>
    <Todo flow="플로우 8. AI 매니저가 질문에 답하기">질문 아래에 붙는 답</Todo>
  </section>
);
