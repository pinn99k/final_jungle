import {
  type FC,
  type FormEvent,
  useEffect,
  useLayoutEffect,
  useRef,
} from "react";
import { Link } from "react-router";
import type { Broadcast, BroadcastNotice } from "../api/broadcasts";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import type { Live } from "../live/useLive";
import { NoticeBar } from "./NoticeBar";
import { elapsed } from "../ui/format";
import { Button, FOCUS, Todo } from "../ui/parts";
import { type Draft, useChat } from "./useChat";

type Props = {
  broadcast: Broadcast;
  /** useNotice로 고른 마지막 공지. */
  notice: BroadcastNotice | null;
  live: Live;
};

const MAX_LENGTH = 200;
const NEAR_BOTTOM_PX = 48;

/** 채팅 자리. 목록과 보내는 일은 useChat이 맡는다. */
export const ChatArea: FC<Props> = ({ broadcast, notice, live }) => {
  const { chats, draft, error, reload, write, submit } = useChat(
    broadcast.id,
    live,
  );
  const list = useRef<HTMLDivElement>(null);
  // 지난 글을 올려 보는 중이면 새 글이 와도 끌어내리지 않는다.
  const following = useRef(true);
  const height = useRef(0);

  useLayoutEffect(() => {
    const box = list.current;
    if (box && following.current) box.scrollTop = box.scrollHeight;
  }, [chats]);

  // 공지가 붙거나 바뀌어 목록이 줄어도 보던 마지막 글이 가려지지 않게 한다.
  useEffect(() => {
    const box = list.current;
    if (!box) return;
    const observer = new ResizeObserver(() => {
      height.current = box.clientHeight;
      if (following.current) box.scrollTop = box.scrollHeight;
    });
    observer.observe(box);
    return () => observer.disconnect();
  }, []);

  const onScroll = () => {
    const box = list.current;
    // 새 글과 공지가 한꺼번에 오면 목록이 준 것을 위의 observer보다 먼저 안다. 사람이 올려 본 것이 아니다.
    if (!box || box.clientHeight !== height.current) return;
    following.current =
      box.scrollHeight - box.scrollTop - box.clientHeight < NEAR_BOTTOM_PX;
  };

  return (
    <section aria-label="채팅" className="h-full">
      <div className="flex h-full flex-col">
        {/* 끝난 방송에서는 내려간다. */}
        <NoticeBar notice={broadcast.status === "LIVE" ? notice : null} />
        <div
          ref={list}
          onScroll={onScroll}
          role="log"
          aria-label="채팅 목록"
          // 키보드로도 지난 글을 올려 볼 수 있게 한다.
          tabIndex={0}
          className="min-h-0 flex-1 overflow-y-auto px-4 py-3 text-body-14"
        >
          <Todo flow="플로우 8. AI 매니저가 질문에 답하기">
            질문 아래에 붙는 답
          </Todo>
          {error && (
            <p className="mb-2 text-dark-danger">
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
          {!error && chats.length === 0 && (
            <p className="text-dark-muted">아직 올라온 채팅이 없어요.</p>
          )}
          <ul className="flex flex-col gap-2">
            {chats.map(({ id, nickname, body, offsetMs }) => (
              <li key={id} className="break-words">
                <span className="mr-1 text-caption-12 text-dark-muted tabular-nums">
                  {elapsed(offsetMs)}
                </span>
                <b className="mr-1">{nickname}</b>
                {body}
              </li>
            ))}
          </ul>
        </div>
        <ChatForm
          status={broadcast.status}
          draft={draft}
          onWrite={write}
          onSubmit={() => {
            following.current = true;
            submit();
          }}
        />
      </div>
    </section>
  );
};

function problem({ state, code }: Draft) {
  if (state !== "failed") return;
  if (code === "INVALID_STATE")
    return "방송 중이 아니라서 채팅을 올릴 수 없어요.";
  if (code === "PROFANITY") return "부적절한 단어가 있어 올리지 않았어요.";
  if (code === undefined || code === "INTERNAL_ERROR")
    return "전송되지 않았어요. 잠시 뒤 다시 눌러 주세요.";
  return "올릴 수 없는 글이에요.";
}

function ChatForm({
  status,
  draft,
  onWrite,
  onSubmit,
}: {
  status: Broadcast["status"];
  draft: Draft;
  onWrite: (body: string) => void;
  onSubmit: () => void;
}) {
  const member = useMember();
  const fromHere = useFromHere();
  const sending = draft.state === "sending";
  const ready = !sending && draft.body.trim() !== "";
  const failure = problem(draft);

  if (status !== "LIVE" || !member) {
    return (
      <p className="flex min-h-11 items-center border-t border-dark-line px-4 py-3 text-body-14 text-dark-muted">
        {status === "SCHEDULED" && "방송이 시작되면 채팅할 수 있어요."}
        {status === "ENDED" && "방송이 끝나서 채팅을 쓸 수 없어요."}
        {status === "LIVE" && member === null && (
          <span>
            채팅을 쓰려면{" "}
            <Link
              to="/login"
              state={fromHere}
              className={`-my-3 inline-flex min-h-11 items-center underline ${FOCUS}`}
            >
              로그인
            </Link>
            해 주세요.
          </span>
        )}
      </p>
    );
  }

  const onForm = (event: FormEvent) => {
    event.preventDefault();
    if (ready) onSubmit();
  };

  return (
    <form
      onSubmit={onForm}
      className="flex flex-wrap gap-2 border-t border-dark-line p-3"
    >
      {failure && (
        <p role="alert" className="w-full text-body-14 text-dark-danger">
          {failure}
        </p>
      )}
      <input
        aria-label="채팅 쓰기"
        placeholder="채팅을 입력하세요"
        autoComplete="off"
        maxLength={MAX_LENGTH}
        value={draft.body}
        readOnly={sending}
        onChange={(event) => onWrite(event.target.value)}
        className="min-h-11 min-w-0 flex-1 border border-dark-line bg-dark-panel px-3 text-base placeholder:text-dark-muted"
      />
      <Button type="submit" tone="plain" disabled={!ready}>
        보내기
      </Button>
    </form>
  );
}
