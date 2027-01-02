import {
  type FC,
  type FormEvent,
  Fragment,
  type RefObject,
  useId,
  useMemo,
  useRef,
  useState,
} from "react";
import { MAX_CHAT, mention, mentionParts } from "./chatMention";
import { chatTime, unreadAfter } from "./chatReading";
import { createPortal } from "react-dom";
import type { Broadcast, BroadcastNotice } from "../api/broadcasts";
import type { HostReply as Reply } from "../api/hostLines";
import { GuestDialog } from "../auth/GuestDialog";
import { useMember } from "../auth/member";
import type { Live } from "../live/useLive";
import { NoticeBar } from "./NoticeBar";
import { NextIcon, SendIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import mascot from "./presenter.webp";
import { AiManager } from "./AiManager";
import { ChatIcon } from "./BroadcastIcons";
import { useChatScroll } from "./useChatScroll";
import { type Draft, type Warning, useChat } from "./useChat";
import { QuestionChoice, SellerAnswerLine } from "./LiveQuestions";
import { useQuestionLines } from "./useQuestionLines";
import "./chatArea.css";

type Props = {
  broadcast: Broadcast;
  /** useNotice로 고른 마지막 공지. */
  notice: BroadcastNotice | null;
  live: Live;
  productQa?: boolean;
  currentProductId?: number;
  /**
   * 좁은 화면에서 목록을 카메라 위에 글자만 띄우고, 쓰는 칸은 그 아래에 둔다. 바깥이 Stage의 격자여야 한다. 넓은
   * 화면에서는 늘 오른쪽 칸이다.
   */
  overCamera?: boolean;
  sellerInbox?: React.ReactNode;
  replaying?: boolean;
  /** 시청자가 PC에서 영상 위에 띄우기로 선택한 채팅의 자리. */
  overlay?: HTMLElement | null;
  overlaySize?: string;
};

/** 눕힌 휴대폰에서는 화면이 넘친다. 상품까지 내려도 채팅과 쓰는 칸은 그대로 보이게 붙여 둔다. 상단 바의 높이를 뺀다. */
const BESIDE_CAMERA =
  "wide:col-start-2 wide:sticky wide:row-span-full wide:flex wide:min-h-0 wide:flex-col";

/** 뒤에 어떤 영상이 와도 읽히게, 밝은 글자에 검은 테두리를 두르고 아래로 갈수록 어두운 막을 깐다. */
const OVER_CAMERA =
  "narrow:on-camera:bg-linear-to-t narrow:on-camera:from-black/60 narrow:on-camera:to-transparent narrow:mask-t-from-[calc(100%-1.5rem)] narrow:pt-6 narrow:pb-2 narrow:font-semibold narrow:on-camera:text-white narrow:on-camera:text-shadow-outline";

const TIP = "border-t border-gray-200 bg-white px-4 py-2 text-body-14";
/** 입력 안내가 나오면 대화 목록만 줄여 마지막 글과 진행 버튼이 가려지지 않게 한다. */
const HOST_TIP = `stage-tip shrink-0 overflow-y-auto ${TIP}`;
const BELOW_CHAT = `viewer-tip shrink-0 ${TIP}`;

const NEAR_BOTTOM_PX = 48;

// 같은 이름에는 언제나 같은 바탕을 쓴다. 이름과 글은 흰 배경에 둔다.
const INITIALS = ["bg-leaf", "bg-clay", "bg-moss", "bg-plum", "bg-gray-500"];

/** 채팅 자리. 목록과 보내는 일은 useChat이 맡는다. */
export const ChatArea: FC<Props> = ({
  broadcast,
  notice,
  live,
  productQa,
  currentProductId,
  overCamera = false,
  sellerInbox,
  replaying = false,
  overlay,
  overlaySize,
}) => {
  const { chats, replies, draft, banned, error, reload, write, submit } =
    useChat(broadcast.id, live, broadcast.host?.replies);
  const [lastRead, setLastRead] = useState<{ chat: number; answer: number }>();
  const me = useMember();
  const input = useRef<HTMLInputElement>(null);
  const [tooLong, reportOverflow] = useState(false);
  function replyTo(nickname: string) {
    const field = input.current;
    if (!field || field.readOnly) return;
    const next = mention(nickname, field.value);
    reportOverflow(next === null);
    if (next !== null) write(next);
    field.focus();
    requestAnimationFrame(() =>
      field.setSelectionRange(field.value.length, field.value.length),
    );
  }
  const { lines, latestAnswer } = useQuestionLines(live, chats);
  const unread = unreadAfter(lines, lastRead?.chat, lastRead?.answer);
  const products = broadcast.products ?? [];
  const selected = draft.questionProductId;
  const missing = selected != null && !products.some((p) => p.id === selected);
  const messages = useMemo(() => [lines, replies], [lines, replies]);
  const { list, onScroll, followLatest } = useChatScroll<HTMLDivElement>({
    messages,
    overlay,
    size: overlaySize,
    threshold: NEAR_BOTTOM_PX,
    onFollowChange: (following) => {
      setLastRead(
        following
          ? undefined
          : { chat: chats.at(-1)?.id ?? 0, answer: latestAnswer },
      );
    },
  });

  const showLatest = () => {
    followLatest();
    list.current?.focus({ preventScroll: true });
  };

  // 채팅 수신과 입력 중인 글은 그대로 두고, 표시할 자리만 바꾼다.
  const content = (
    <section
      aria-label="채팅"
      className={
        overlay
          ? "screen-chat"
          : overCamera
            ? `stage-chat ${broadcast.status === "LIVE" ? "stage-chat-live" : "narrow:contents"} ${BESIDE_CAMERA}`
            : "flex h-full flex-col"
      }
    >
      {/* 진행하는 휴대폰에서는 채팅이 카메라 위에 떠 있어 붙일 자리가 없다. 공지 쓰는 칸 아래에 적는다. */}
      {!overlay && (
        <div className={`shrink-0 ${overCamera ? "narrow:hidden" : ""}`}>
          {overCamera && (
            <h2 className="stage-chat-title">
              <ChatIcon />
              실시간 채팅
            </h2>
          )}
          <NoticeBar
            notice={broadcast.status === "LIVE" ? notice : null}
            viewer={!overCamera}
          />
          {replaying ? (
            <p className="bg-brand-50 px-3 py-2 text-caption-13 font-bold text-brand-600">
              채팅은 지금 방송과 함께 이어져요.
            </p>
          ) : (
            !overCamera &&
            !broadcast.host &&
            broadcast.status === "LIVE" &&
            !productQa && <AiManager />
          )}
        </div>
      )}
      <div
        ref={list}
        onScroll={onScroll}
        role="log"
        aria-label="채팅 목록"
        // 키보드로도 지난 글을 올려 볼 수 있게 한다.
        tabIndex={0}
        className={`min-h-0 flex-1 overflow-y-auto px-4 text-body-14 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 ${overCamera ? `py-3 ${OVER_CAMERA}` : "viewer-log py-3 lg:py-4"} ${overCamera && broadcast.status !== "LIVE" ? "narrow:hidden" : ""}`}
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
        {!error && lines.length === 0 && (
          <p
            className={
              overCamera
                ? "wide:text-gray-500"
                : "flex h-full flex-col items-center justify-center gap-1 text-center font-medium text-gray-500"
            }
          >
            {!overCamera && broadcast.status !== "LIVE" && (
              <img
                src={mascot}
                alt=""
                className="min-h-0 w-20 max-h-1/2 object-contain lg:w-28"
              />
            )}
            {broadcast.status === "LIVE" ? (
              overCamera ? (
                "첫 채팅이 여기에 표시돼요."
              ) : productQa ? (
                <>
                  <span className="font-bold">채팅은 모두에게 보여요.</span>
                  <span className="text-caption-13 break-keep">
                    상품의 ‘AI 질문’은 나만 볼 수 있어요.
                  </span>
                </>
              ) : (
                "채팅은 모두에게 보여요."
              )
            ) : (
              "아직 올라온 채팅이 없어요."
            )}
          </p>
        )}
        <ul className={`flex flex-col ${overCamera ? "gap-2" : "gap-3"}`}>
          {lines.map((entry) => {
            if ("answer" in entry)
              return (
                <SellerAnswerLine
                  key={"answer-" + entry.id}
                  item={entry}
                  unread={unread.first === "answer-" + entry.id}
                  products={products}
                />
              );
            const { id, nickname, body, offsetMs, mine, questionProductId } =
              entry;
            const own = !!me && me.id === mine;
            const stamp = chatTime(broadcast.startedAt, offsetMs);
            const time = stamp && <time dateTime={stamp}>{stamp}</time>;
            const name = (
              <>
                {!own && me && broadcast.status === "LIVE" && !banned ? (
                  <button
                    type="button"
                    aria-label={nickname + "님에게 답장"}
                    className={
                      "min-h-11 min-w-11 text-left font-bold underline-offset-4 hover:underline " +
                      FOCUS
                    }
                    disabled={draft.state === "sending"}
                    // 입력 안내가 닫히면 클릭이 끝나기 전에 이름 위치가 바뀐다.
                    onMouseDown={(event) => {
                      if (document.activeElement === input.current)
                        event.preventDefault();
                    }}
                    onClick={() => replyTo(nickname)}
                  >
                    {nickname}
                  </button>
                ) : (
                  nickname
                )}
                {own && (
                  <span className="ml-1 rounded bg-brand-100 px-1 text-caption-12 font-bold text-brand-900">
                    나
                  </span>
                )}
              </>
            );
            const parts = mentionParts(body, me?.nickname);
            const addressed = parts.length > 1;
            const partsToShow = addressed
              ? parts.map((part, index) =>
                  index % 2 === 1 ? (
                    <span
                      key={index}
                      className="chat-mention text-brand-600 narrow:on-camera:text-brand-400"
                    >
                      {part}
                    </span>
                  ) : (
                    part
                  ),
                )
              : body;
            const message = questionProductId ? (
              <>
                <span className="mr-1 rounded bg-brand-50 px-1 text-caption-12 font-bold text-brand-600 text-shadow-none">
                  질문 ·{" "}
                  {products.find((p) => p.id === questionProductId)?.name ??
                    "상품"}
                </span>
                {partsToShow}
              </>
            ) : (
              partsToShow
            );
            const flags = {
              "data-unread": id === unread.first || undefined,
              "data-own": own || undefined,
              "data-mentioned": addressed || undefined,
            };
            const line = overCamera ? (
              <li
                data-chat-id={id}
                {...flags}
                className="stage-chat-message flow-root wrap-anywhere"
              >
                <span className="float-right ml-2 text-caption-12 leading-6 text-gray-500 tabular-nums narrow:hidden">
                  {time}
                </span>
                <b className="mr-2 font-extrabold text-brand-600 narrow:on-camera:text-brand-400">
                  {name}
                </b>
                {message}
              </li>
            ) : (
              <li
                data-chat-id={id}
                {...flags}
                className="flex items-center gap-2.5"
              >
                <span
                  aria-hidden="true"
                  className={`chat-avatar grid size-6 shrink-0 place-items-center rounded-full text-caption-12 font-extrabold text-white ${INITIALS[Array.from(nickname).reduce((key, c) => (key * 31 + c.charCodeAt(0)) % INITIALS.length, 0)]}`}
                >
                  {Array.from(nickname)[0]}
                </span>
                <p className="min-w-0 flex-1 leading-6 wrap-anywhere lg:text-body-15 lg:leading-6">
                  <b className="mr-2">{name}</b>
                  {message}
                </p>
                <span className="shrink-0 text-caption-12 leading-6 text-gray-500 tabular-nums">
                  {time}
                </span>
              </li>
            );
            return (
              <Fragment key={id}>
                {line}
                {replies
                  .filter(({ after }) => after === id)
                  .map((reply) => (
                    <HostReply key={reply.id} reply={reply} />
                  ))}
              </Fragment>
            );
          })}
        </ul>
      </div>
      {unread.count > 0 && (
        <div className="relative flex shrink-0 justify-center">
          <Button
            tone="plain"
            onClick={showLatest}
            className="absolute bottom-2 gap-2 rounded-full! border-brand-400! text-brand-600! shadow-float"
          >
            새 채팅 {unread.count}개 보기
            <NextIcon className="size-4 rotate-90" />
          </Button>
        </div>
      )}
      <ChatForm
        control={
          sellerInbox ||
          (!overCamera &&
            me?.role === "BUYER" &&
            broadcast.status === "LIVE" &&
            (products.length > 0 || selected != null) &&
            !banned && (
              <QuestionChoice
                products={products}
                current={currentProductId}
                value={missing ? 0 : selected}
                disabled={draft.state === "sending"}
                select={(value) => write(draft.body, value)}
              />
            ))
        }
        input={input}
        tooLong={tooLong}
        status={broadcast.status}
        viewer={!overCamera}
        replaying={replaying}
        draft={missing ? { ...draft, questionProductId: 0 } : draft}
        banned={banned}
        onWrite={(body) => {
          reportOverflow(false);
          write(body);
        }}
        onSubmit={() => {
          if (missing) return;
          followLatest();
          submit();
        }}
      />
    </section>
  );
  return overlay ? createPortal(content, overlay) : content;
};

/** AI가 누구에게 무엇이라고 답했는지. */
function HostReply({ reply: { id, nicknames, body, by } }: { reply: Reply }) {
  return (
    <li
      data-chat-id={id}
      className="flex items-start gap-2 rounded-xl bg-brand-50 px-3 py-2 text-gray-900"
    >
      <img src={mascot} alt="" className="size-6 shrink-0 object-contain" />
      <p className="min-w-0 flex-1 leading-6 wrap-anywhere lg:text-body-15 lg:leading-6">
        <b className="mr-2 text-brand-600">
          {by === "HOST" ? "AI 진행자" : "AI 매니저"}
        </b>
        <span className="text-caption-12 text-gray-500">
          {nicknames.join(", ")}님에게
        </span>
        <span className="block">{body}</span>
      </p>
    </li>
  );
}

function problem({ state, code }: Draft) {
  if (state !== "failed") return;
  if (code === "UNAUTHORIZED")
    return "로그인이 풀렸어요. 새로 고친 뒤 다시 해 주세요.";
  if (code === "INVALID_STATE")
    return "방송 중이 아니라서 채팅을 올릴 수 없어요.";
  if (code === "NOT_FOUND") return "질문할 상품을 다시 선택해 주세요.";
  if (code === "VALIDATION_ERROR")
    return "개인정보를 빼고 내용을 확인해 주세요.";
  if (code === "PROFANITY") return "부적절한 단어가 있어 올리지 않았어요.";
  if (code === "CHAT_TOO_FAST") return "채팅을 너무 많이 썼어요.";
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
function Failure({
  draft,
  text,
  className,
}: {
  draft: Draft;
  text: string;
  className: string;
}) {
  const { rest, code } = draft;
  return (
    <p className={`${className} text-danger`}>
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
  "같은 말을 되풀이하거나 너무 많이 쓰면 경고를 받고 10초 쉬어요. 경고가 3번을 넘으면 1분씩 쉬고, 6번을 넘으면 방송이 끝날 때까지 못 써요.";

function ChatForm({
  control,
  input,
  tooLong,
  status,
  viewer,
  replaying,
  draft,
  banned,
  onWrite,
  onSubmit,
}: {
  control?: React.ReactNode;
  input: RefObject<HTMLInputElement | null>;
  tooLong: boolean;
  status: Broadcast["status"];
  viewer: boolean;
  replaying: boolean;
  draft: Draft;
  /** 도배가 이어져 이 방송에서는 더 쓸 수 없다. */
  banned: boolean;
  onWrite: (body: string) => void;
  onSubmit: () => void;
}) {
  const member = useMember();
  const sending = draft.state === "sending";
  const ready =
    !sending &&
    !draft.rest &&
    draft.body.trim() !== "" &&
    draft.questionProductId !== 0;
  const failure = problem(draft);
  // 처음 쓰려는 사람에게 막는 기준을 미리 알린다. 한 번 보낸 뒤에는 채팅을 가리지 않게 치운다.
  const [focused, setFocused] = useState(false);
  const [wrote, setWrote] = useState(false);
  const [starting, setStarting] = useState(false);
  const rulesId = useId();
  const rules = focused && !wrote && !failure;
  const spacing = viewer
    ? "viewer-input min-h-15 py-2 lg:min-h-[69px] lg:py-3"
    : "min-h-[69px] py-3";

  // 방송이 끝나 채팅 폼이 안내로 바뀌어도 열어 둔 문의와 답변 초안을 유지한다.
  const writer = (children: React.ReactNode) =>
    control ? (
      <div
        key="writer"
        className="chat-writer shrink-0"
        data-selecting={draft.questionProductId != null || undefined}
      >
        {control}
        {children}
      </div>
    ) : (
      children
    );

  // 쓰는 칸과 안내는 높이가 같다. 방송이 시작되고 끝날 때, 올리지 못했을 때도 둘레가 움직이지 않는다.
  if (status !== "LIVE" || !member || banned) {
    const guest = starting && member === null && (
      <GuestDialog onClose={() => setStarting(false)} />
    );
    const note = (
      <p
        className={`flex shrink-0 items-center border-t border-gray-200 px-4 text-body-14 text-gray-500 ${spacing}`}
      >
        {status === "SCHEDULED" && "방송이 시작되면 채팅할 수 있어요."}
        {status === "ENDED" && "방송이 끝나서 채팅을 쓸 수 없어요."}
        {status === "LIVE" && member === null && (
          <button
            type="button"
            onClick={() => setStarting(true)}
            className={`group flex w-full min-h-11 cursor-pointer items-center gap-2 rounded-xl bg-gray-50 px-3 text-gray-900 hover:bg-brand-50 motion-safe:transition-colors ${FOCUS}`}
          >
            <SendIcon className="size-5 text-brand-600" />
            <span>채팅하기</span>
            <NextIcon className="ml-auto size-4 text-brand-600 motion-safe:transition-transform motion-safe:group-hover:translate-x-0.5" />
          </button>
        )}
        {status === "LIVE" && member && (
          <span role="alert">
            도배가 이어져서 이 방송에서는 채팅을 쓸 수 없어요.
          </span>
        )}
      </p>
    );
    return (
      <>
        {writer(note)}
        {guest}
      </>
    );
  }

  const onForm = (event: FormEvent) => {
    event.preventDefault();
    if (!ready) return;
    setWrote(true);
    onSubmit();
  };

  const tip = viewer ? BELOW_CHAT : HOST_TIP;
  const tips = (
    <>
      {tooLong && (
        <p className={tip + " text-danger"} role="status">
          이름을 넣으려면 글을 조금 줄여 주세요.
        </p>
      )}
      {!tooLong && rules && (
        <p id={rulesId} className={`${tip} text-gray-500`}>
          {RULES}
        </p>
      )}
      {failure && <Failure draft={draft} text={failure} className={tip} />}
    </>
  );
  return (
    <>
      {tips}
      {writer(
        <form
          onSubmit={onForm}
          className={`chat-compose relative flex shrink-0 gap-2 border-t border-gray-200 px-3 ${spacing}`}
        >
          <input
            ref={input}
            data-counting={draft.body.length >= 160 || undefined}
            aria-label="채팅 쓰기"
            aria-describedby={rules ? rulesId : undefined}
            onFocus={() => setFocused(true)}
            onBlur={() => setFocused(false)}
            placeholder={
              draft.questionProductId != null
                ? "공개 질문을 입력하세요"
                : replaying
                  ? "지금 방송에 채팅하기"
                  : viewer
                    ? "채팅을 입력하세요"
                    : "시청자에게 답장하기"
            }
            autoComplete="off"
            maxLength={MAX_CHAT}
            value={draft.body}
            readOnly={sending}
            onChange={(event) => onWrite(event.target.value)}
            className="min-h-11 min-w-0 flex-1 rounded-full bg-gray-100 px-4 text-title-16 placeholder:text-gray-500 focus:outline-2 focus:-outline-offset-2 focus:outline-gray-900 @max-[250px]/rail:px-2"
          />
          {draft.body.length >= 160 && (
            <span className="chat-counter pointer-events-none absolute top-1/2 right-17 -translate-y-1/2 text-caption-12 tabular-nums text-gray-500">
              {draft.body.length}/{MAX_CHAT}
            </span>
          )}
          <Button
            type="submit"
            disabled={!ready}
            className="size-11 shrink-0 rounded-full! p-0!"
          >
            <SendIcon className="size-5" />
            <span className="sr-only">보내기</span>
          </Button>
        </form>,
      )}
    </>
  );
}
