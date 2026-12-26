import {
  type FC,
  type FormEvent,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import type { Broadcast } from "../api/broadcasts";
import { Link } from "../app/router";
import { useMember } from "../auth/member";
import type { Live } from "../live/useLive";
import { elapsed } from "../ui/format";
import { Button, Todo } from "../ui/parts";
import { type MyChat, useChat } from "./useChat";

type Props = { broadcast: Broadcast; live: Live };

const MAX_LENGTH = 200;
const NEAR_BOTTOM_PX = 48;

/** 채팅 자리. 목록과 보내는 일은 useChat이 맡는다. */
export const ChatArea: FC<Props> = ({ broadcast, live }) => {
  const { chats, mine, error, reload, write, retry, discard } = useChat(
    broadcast.id,
    live,
  );
  const list = useRef<HTMLDivElement>(null);
  // 지난 글을 올려 보는 중이면 새 글이 와도 끌어내리지 않는다.
  const following = useRef(true);

  useLayoutEffect(() => {
    const box = list.current;
    if (box && following.current) box.scrollTop = box.scrollHeight;
  }, [chats, mine]);

  const onScroll = () => {
    const box = list.current;
    if (!box) return;
    following.current =
      box.scrollHeight - box.scrollTop - box.clientHeight < NEAR_BOTTOM_PX;
  };

  return (
    <section aria-label="채팅">
      <div className="mb-3 rounded-lg border border-neutral-300 bg-white">
        <div
          ref={list}
          onScroll={onScroll}
          role="log"
          aria-label="채팅 목록"
          // 키보드로도 지난 글을 올려 볼 수 있게 한다.
          tabIndex={0}
          className="h-72 overflow-y-auto p-3 text-sm"
        >
          {error && (
            <p className="mb-2 text-red-700">
              채팅을 불러오지 못했어요.{" "}
              <button
                type="button"
                onClick={reload}
                className="min-h-11 underline"
              >
                다시 불러오기
              </button>
            </p>
          )}
          {!error && chats.length === 0 && mine.length === 0 && (
            <p className="text-neutral-600">아직 올라온 채팅이 없어요.</p>
          )}
          <ul className="flex flex-col gap-2">
            {chats.map(({ id, nickname, body, offsetMs }) => (
              <li key={id} className="break-words">
                <span className="mr-1 text-xs text-neutral-600">
                  {elapsed(offsetMs)}
                </span>
                <b className="mr-1">{nickname}</b>
                {body}
              </li>
            ))}
            {mine.map((chat) => (
              <MyChatRow
                key={chat.clientId}
                chat={chat}
                onRetry={() => retry(chat)}
                onDiscard={() => discard(chat)}
              />
            ))}
          </ul>
        </div>
        <ChatForm
          status={broadcast.status}
          onWrite={(body) => {
            following.current = true;
            write(body);
          }}
        />
      </div>
      <Todo flow="플로우 5. 채팅하기">좋아요</Todo>
      <Todo flow="플로우 8. AI 매니저가 질문에 답하기">
        질문 아래에 붙는 답
      </Todo>
    </section>
  );
};

/** 아직 모두에게 보이지 않은 내 글. */
function MyChatRow({
  chat,
  onRetry,
  onDiscard,
}: {
  chat: MyChat;
  onRetry: () => void;
  onDiscard: () => void;
}) {
  if (chat.state === "sending") {
    return (
      <li className="break-words text-neutral-600">
        {chat.body} <span className="text-xs">보내는 중</span>
      </li>
    );
  }
  return (
    <li className="break-words">
      {chat.body}
      <span className="flex flex-wrap items-center gap-3 text-red-700">
        {chat.state === "failed"
          ? "보내지 못했어요."
          : chat.code === "INVALID_STATE"
            ? "방송 중이 아니라서 올리지 못했어요."
            : "올릴 수 없는 글이에요."}
        {chat.state === "failed" && (
          <button
            type="button"
            onClick={onRetry}
            className="min-h-11 min-w-11 underline"
          >
            다시 보내기
          </button>
        )}
        <button
          type="button"
          onClick={onDiscard}
          className="min-h-11 min-w-11 underline"
        >
          지우기
        </button>
      </span>
    </li>
  );
}

function ChatForm({
  status,
  onWrite,
}: {
  status: Broadcast["status"];
  onWrite: (body: string) => void;
}) {
  const member = useMember();
  const [body, setBody] = useState("");
  const text = body.trim();

  if (status !== "LIVE" || !member) {
    return (
      <p className="flex min-h-11 items-center border-t border-neutral-300 px-3 text-sm text-neutral-600">
        {status === "SCHEDULED" && "방송이 시작되면 채팅할 수 있어요."}
        {status === "ENDED" && "방송이 끝나서 채팅을 쓸 수 없어요."}
        {status === "LIVE" && member === null && (
          <span>
            채팅을 쓰려면{" "}
            <Link to="/login" className="underline">
              로그인
            </Link>
            해 주세요.
          </span>
        )}
      </p>
    );
  }

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!text) return;
    onWrite(text);
    setBody("");
  };

  return (
    <form
      onSubmit={submit}
      className="flex gap-2 border-t border-neutral-300 p-2"
    >
      <input
        aria-label="채팅 쓰기"
        placeholder="채팅을 입력하세요"
        autoComplete="off"
        maxLength={MAX_LENGTH}
        value={body}
        onChange={(event) => setBody(event.target.value)}
        className="min-h-11 min-w-0 flex-1 rounded-lg border border-neutral-300 px-3 text-base"
      />
      <Button type="submit" disabled={!text}>
        보내기
      </Button>
    </form>
  );
}
