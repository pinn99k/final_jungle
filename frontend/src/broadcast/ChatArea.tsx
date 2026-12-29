import {
  type FC,
  type FormEvent,
  Fragment,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { Link } from "react-router";
import type { Broadcast, BroadcastNotice } from "../api/broadcasts";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import type { Live } from "../live/useLive";
import { NoticeBar } from "./NoticeBar";
import { elapsed } from "../ui/format";
import { NextIcon, SendIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import mascot from "./presenter.webp";
import { AiManager } from "./AiManager";
import {
  type Draft,
  type HostReply as Reply,
  type Warning,
  useChat,
} from "./useChat";

type Props = {
  broadcast: Broadcast;
  /** useNotice로 고른 마지막 공지. */
  notice: BroadcastNotice | null;
  live: Live;
  /**
   * 좁은 화면에서 목록을 카메라 위에 글자만 띄우고, 쓰는 칸은 그 아래에 둔다. 바깥이 Stage의 격자여야 한다. 넓은
   * 화면에서는 늘 오른쪽 칸이다.
   */
  overCamera?: boolean;
};

/** 눕힌 휴대폰에서는 화면이 넘친다. 상품까지 내려도 채팅과 쓰는 칸은 그대로 보이게 붙여 둔다. 65px은 상단 바의 높이다. */
const BESIDE_CAMERA =
  "wide:col-start-2 wide:sticky wide:top-0 wide:row-span-full wide:h-[min(100%,100dvh-65px)] wide:flex wide:min-h-0 wide:flex-col wide:border-l wide:border-gray-200";

/** 뒤에 어떤 영상이 와도 읽히게, 밝은 글자에 검은 테두리를 두르고 아래로 갈수록 어두운 막을 깐다. */
const OVER_CAMERA =
  "narrow:z-10 narrow:col-start-1 narrow:row-start-2 narrow:h-[calc(var(--camera)*0.6)] narrow:self-end narrow:on-camera:bg-linear-to-t narrow:on-camera:from-black/60 narrow:on-camera:to-transparent narrow:mask-t-from-[calc(100%-1.5rem)] narrow:pt-6 narrow:pb-2 narrow:font-semibold narrow:on-camera:text-white narrow:on-camera:text-shadow-outline";

/** 쓰는 칸 위에 겹치는 안내. 자리를 차지하지 않아 둘레가 움직이지 않는다. */
const ABOVE_INPUT =
  "absolute inset-x-0 bottom-full z-10 border-t border-gray-200 bg-white px-4 py-2 text-body-14";

const MAX_LENGTH = 200;
const NEAR_BOTTOM_PX = 48;

// 같은 이름에는 언제나 같은 바탕을 쓴다. 이름과 글은 흰 배경에 둔다.
const INITIALS = [
  "bg-brand-50 text-brand-600",
  "bg-peach text-fruit-ink",
  "bg-mint text-leaf",
  "bg-blush text-berry",
  "bg-sky text-ocean",
];

/** 채팅 자리. 목록과 보내는 일은 useChat이 맡는다. */
export const ChatArea: FC<Props> = ({
  broadcast,
  notice,
  live,
  overCamera = false,
}) => {
  const { chats, replies, draft, banned, error, reload, write, submit } =
    useChat(broadcast.id, live);
  const list = useRef<HTMLDivElement>(null);
  // 지난 글을 올려 보는 중이면 새 글이 와도 끌어내리지 않는다.
  const following = useRef(true);
  const height = useRef(0);
  const [lastRead, setLastRead] = useState<number>();
  const latest = chats.at(-1)?.id;

  useLayoutEffect(() => {
    const box = list.current;
    if (box && following.current) box.scrollTop = box.scrollHeight;
  }, [chats, replies]);

  // 공지가 붙거나 휴대폰을 눕히거나 자판이 올라와 목록이 줄어도 보던 마지막 글이 가려지지 않게 한다.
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
    const nearBottom =
      box.scrollHeight - box.scrollTop - box.clientHeight < NEAR_BOTTOM_PX;
    if (following.current === nearBottom) return;
    following.current = nearBottom;
    if (!overCamera) setLastRead(nearBottom ? undefined : latest);
  };

  const showLatest = () => {
    const box = list.current;
    if (!box) return;
    following.current = true;
    setLastRead(undefined);
    box.scrollTop = box.scrollHeight;
    box.focus({ preventScroll: true });
  };

  return (
    <section
      aria-label="채팅"
      className={
        overCamera ? `contents ${BESIDE_CAMERA}` : "flex h-full flex-col"
      }
    >
      {/* 진행하는 휴대폰에서는 채팅이 카메라 위에 떠 있어 붙일 자리가 없다. 공지 쓰는 칸 아래에 적는다. */}
      <div className={`shrink-0 ${overCamera ? "narrow:hidden" : ""}`}>
        <NoticeBar
          notice={broadcast.status === "LIVE" ? notice : null}
          viewer={!overCamera}
        />
        <AiManager host={overCamera} />
      </div>
      <div
        ref={list}
        onScroll={onScroll}
        role="log"
        aria-label="채팅 목록"
        // 키보드로도 지난 글을 올려 볼 수 있게 한다.
        tabIndex={0}
        className={`min-h-0 flex-1 overflow-y-auto px-4 text-body-14 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 ${overCamera ? `py-3 ${OVER_CAMERA}` : "viewer-log py-2 lg:py-4"} ${overCamera && broadcast.status !== "LIVE" ? "narrow:hidden" : ""}`}
      >
        {error && (
          <p
            className={`mb-2 text-danger ${overCamera ? "narrow:on-camera:text-white" : ""}`}
          >
            채팅을 불러오지 못했어요.{" "}
            <button
              type="button"
              onClick={reload}
              className={`min-h-11 font-bold underline underline-offset-4 ${FOCUS}`}
            >
              다시 불러오기
            </button>
          </p>
        )}
        {!error && chats.length === 0 && (
          <p
            className={
              overCamera
                ? "wide:text-gray-500"
                : "flex h-full flex-col items-center justify-center gap-1 text-center font-medium text-gray-500"
            }
          >
            {!overCamera && (
              <img
                src={mascot}
                alt=""
                className="min-h-0 w-20 max-h-1/2 object-contain lg:w-28"
              />
            )}
            아직 올라온 채팅이 없어요.
          </p>
        )}
        <ul
          className={`flex flex-col ${overCamera ? "gap-2" : "gap-3 lg:gap-5"}`}
        >
          {chats.map(({ id, nickname, body, offsetMs }) => (
            <Fragment key={id}>
              {overCamera ? (
                <li className="break-words">
                  <span className="mr-2 text-caption-12 text-gray-500 tabular-nums narrow:hidden">
                    {elapsed(offsetMs)}
                  </span>
                  <b className="mr-1.5 text-brand-600 narrow:on-camera:text-brand-400">
                    {nickname}
                  </b>
                  {body}
                </li>
              ) : (
                <li className="flex items-start gap-2 lg:gap-3">
                  <span
                    aria-hidden="true"
                    className={`grid size-6 shrink-0 place-items-center rounded-full text-caption-12 font-extrabold lg:size-9 lg:text-body-14 ${INITIALS[Array.from(nickname).reduce((key, c) => (key * 31 + c.charCodeAt(0)) % INITIALS.length, 0)]}`}
                  >
                    {Array.from(nickname)[0]}
                  </span>
                  <div className="min-w-0 flex-1 wrap-anywhere leading-6 lg:leading-normal">
                    <span className="mr-2 inline-flex max-w-full items-baseline gap-2 lg:mr-0 lg:flex lg:justify-between">
                      <b className="min-w-0">{nickname}</b>
                      <span className="hidden shrink-0 text-caption-12 text-gray-500 tabular-nums lg:inline">
                        {elapsed(offsetMs)}
                      </span>
                    </span>
                    <span className="lg:block lg:text-body-15">{body}</span>
                  </div>
                  <span className="shrink-0 text-caption-12 leading-6 text-gray-500 tabular-nums lg:hidden">
                    {elapsed(offsetMs)}
                  </span>
                </li>
              )}
              {replies
                .filter(({ after }) => after === id)
                .map((reply) => (
                  <HostReply key={reply.id} reply={reply} />
                ))}
            </Fragment>
          ))}
        </ul>
      </div>
      {lastRead !== undefined && latest !== undefined && latest > lastRead && (
        <div className="relative flex shrink-0 justify-center">
          <Button
            tone="plain"
            onClick={showLatest}
            className="absolute bottom-2 gap-2 rounded-full! border-brand-400! text-brand-600! shadow-float"
          >
            새 채팅 보기
            <NextIcon className="size-4 rotate-90" />
          </Button>
        </div>
      )}
      <ChatForm
        status={broadcast.status}
        viewer={!overCamera}
        draft={draft}
        banned={banned}
        onWrite={write}
        onSubmit={() => {
          following.current = true;
          setLastRead(undefined);
          submit();
        }}
      />
    </section>
  );
};

/** AI 진행자가 누구에게 무엇이라고 답했는지. */
function HostReply({ reply: { nickname, body } }: { reply: Reply }) {
  return (
    <li className="flex items-start gap-2 rounded-xl bg-peach px-3 py-2 text-gray-900 lg:gap-3">
      <img
        src={mascot}
        alt=""
        className="size-6 shrink-0 object-contain lg:size-9"
      />
      <div className="min-w-0 flex-1 wrap-anywhere leading-6 lg:leading-normal">
        <b className="text-fruit-ink">AI 진행자</b>
        <span className="ml-1.5 text-caption-12 text-gray-500">
          {nickname}님에게
        </span>
        <span className="block lg:text-body-15">{body}</span>
      </div>
    </li>
  );
}

function problem({ state, code }: Draft) {
  if (state !== "failed") return;
  if (code === "INVALID_STATE")
    return "방송 중이 아니라서 채팅을 올릴 수 없어요.";
  if (code === "PROFANITY") return "부적절한 단어가 있어 올리지 않았어요.";
  if (code === "CHAT_TOO_FAST") return "채팅을 너무 빨리 썼어요.";
  if (code === "CHAT_REPEATED") return "같은 말을 여러 번 썼어요.";
  if (code === undefined || code === "INTERNAL_ERROR")
    return "전송되지 않았어요. 잠시 뒤 다시 눌러 주세요.";
  return "올릴 수 없는 글이에요.";
}

function warn({ count, limit, nextRestSeconds }: Warning) {
  const next =
    nextRestSeconds === null
      ? "방송이 끝날 때까지"
      : nextRestSeconds % 60 === 0
        ? `${nextRestSeconds / 60}분 동안`
        : `${nextRestSeconds}초 동안`;
  return `경고 ${count}번이에요. ${count < limit ? `${limit}번을 넘기면` : "한 번 더 도배하면"} ${next} 못 써요.`;
}

/** 올리지 못한 까닭. 도배라서 쉬는 중이면 경고와 남은 시간도 알린다. */
function Failure({ draft, text }: { draft: Draft; text: string }) {
  const { rest, code } = draft;
  return (
    <p className={`${ABOVE_INPUT} text-danger`}>
      {/* 남은 시간까지 알림에 넣으면 화면을 읽어 주는 도구가 1초마다 다시 읽는다. */}
      <span role="alert">
        {text}
        {rest?.warning && ` ${warn(rest.warning)}`}
      </span>
      {rest && (
        <span className="block tabular-nums">
          {rest.seconds}초 뒤에{" "}
          {/* 새로 쓴 같은 말은 쉬고 나서도 다시 막힐 수 있다. */}
          {code === "CHAT_REPEATED" ? "다른 말을" : "다시"} 쓸 수 있어요.
        </span>
      )}
    </p>
  );
}

/** 기준은 서버의 FloodGuard가 정한다. 거기를 고치면 이 글도 고친다. */
const RULES =
  "같은 말을 되풀이하거나 너무 빨리 쓰면 경고를 받고 10초 쉬어요. 경고가 3번을 넘으면 1분씩 쉬고, 6번을 넘으면 방송이 끝날 때까지 못 써요.";

function ChatForm({
  status,
  viewer,
  draft,
  banned,
  onWrite,
  onSubmit,
}: {
  status: Broadcast["status"];
  viewer: boolean;
  draft: Draft;
  /** 도배가 이어져 이 방송에서는 더 쓸 수 없다. */
  banned: boolean;
  onWrite: (body: string) => void;
  onSubmit: () => void;
}) {
  const member = useMember();
  const fromHere = useFromHere();
  const sending = draft.state === "sending";
  const ready = !sending && !draft.rest && draft.body.trim() !== "";
  const failure = problem(draft);
  // 처음 쓰려는 사람에게 막는 기준을 미리 알린다. 한 번 보낸 뒤에는 채팅을 가리지 않게 치운다.
  const [focused, setFocused] = useState(false);
  const [wrote, setWrote] = useState(false);
  const rulesId = useId();
  const rules = focused && !wrote && !failure;
  const spacing = viewer
    ? "viewer-input min-h-15 py-2 lg:min-h-[69px] lg:py-3"
    : "min-h-[69px] py-3";

  // 쓰는 칸과 안내는 높이가 같다. 방송이 시작되고 끝날 때, 올리지 못했을 때도 둘레가 움직이지 않는다.
  if (status !== "LIVE" || !member || banned) {
    return (
      <p
        className={`flex shrink-0 items-center border-t border-gray-200 px-4 text-body-14 text-gray-500 ${spacing}`}
      >
        {status === "SCHEDULED" && "방송이 시작되면 채팅할 수 있어요."}
        {status === "ENDED" && "방송이 끝나서 채팅을 쓸 수 없어요."}
        {status === "LIVE" && member === null && (
          <Link
            to="/login"
            state={fromHere}
            className={`group flex w-full min-h-11 items-center gap-2 rounded-xl bg-gray-50 px-3 text-gray-900 hover:bg-brand-50 motion-safe:transition-colors ${FOCUS}`}
          >
            <SendIcon className="size-5 text-brand-600" />
            <span>로그인하고 채팅하기</span>
            <NextIcon className="ml-auto size-4 text-brand-600 motion-safe:transition-transform motion-safe:group-hover:translate-x-0.5" />
          </Link>
        )}
        {status === "LIVE" && member && (
          <span role="alert">
            도배가 이어져서 이 방송에서는 채팅을 쓸 수 없어요.
          </span>
        )}
      </p>
    );
  }

  const onForm = (event: FormEvent) => {
    event.preventDefault();
    if (!ready) return;
    setWrote(true);
    onSubmit();
  };

  return (
    <form
      onSubmit={onForm}
      className={`relative flex shrink-0 gap-2 border-t border-gray-200 px-3 ${spacing}`}
    >
      {rules && (
        <p id={rulesId} className={`${ABOVE_INPUT} text-gray-500`}>
          {RULES}
        </p>
      )}
      {failure && <Failure draft={draft} text={failure} />}
      <input
        aria-label="채팅 쓰기"
        aria-describedby={rules ? rulesId : undefined}
        onFocus={() => setFocused(true)}
        onBlur={() => setFocused(false)}
        placeholder="채팅을 입력하세요"
        autoComplete="off"
        maxLength={MAX_LENGTH}
        value={draft.body}
        readOnly={sending}
        onChange={(event) => onWrite(event.target.value)}
        className="min-h-11 min-w-0 flex-1 rounded-lg border border-gray-300 bg-white px-3 text-title-16 placeholder:text-gray-500 focus:border-brand-600 focus:outline-2 focus:-outline-offset-2 focus:outline-brand-600 @max-[250px]/rail:px-2"
      />
      <Button
        type="submit"
        tone="plain"
        disabled={!ready}
        className={`gap-1.5 ${viewer ? "px-3! @min-[275px]/rail:min-w-23 enabled:border-brand-400 enabled:bg-brand-50 enabled:text-brand-600 enabled:hover:border-brand-600" : ""}`}
      >
        <SendIcon className="size-5 @max-[275px]/rail:hidden" />
        보내기
      </Button>
    </form>
  );
}
