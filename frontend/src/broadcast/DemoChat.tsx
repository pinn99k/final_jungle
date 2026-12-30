import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { HeartFilledIcon, HeartIcon, SendIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import type { DemoChannel } from "./demoChannels";

const viewers = [
  ["여름밤", "bg-leaf"],
  ["산책중", "bg-moss"],
  ["모모", "bg-plum"],
  ["보름달", "bg-gray-500"],
  ["살구씨", "bg-clay"],
];

const questions: Record<DemoChannel["id"], string[]> = {
  desk: [
    "사무실에서 써도 괜찮을까요?",
    "키보드랑 마우스 색이 잘 어울려요",
    "손목받침 길이가 어느 정도예요?",
    "노트북에도 연결할 수 있나요?",
    "손이 작은 편인데 괜찮을까요?",
    "세 개 같이 놓은 모습도 보고 싶어요",
    "책상 새로 꾸미는 중이라 보고 있어요",
  ],
  set: [
    "한 상자에 몇 개씩 들어 있나요?",
    "선물 포장도 궁금해요",
    "비누 향은 고를 수 있어요?",
    "치약 용량도 보여주세요",
    "집들이 선물로 보고 있어요",
    "상자 안쪽도 한 번 더 볼 수 있을까요?",
    "비누랑 치약 따로도 있네요",
  ],
  soap: [
    "어떤 향이 제일 은은한가요?",
    "손에 올려서 크기 한번 보여주세요",
    "거품 내는 팁 궁금해요",
    "다 쓰고 나서 어떻게 보관해요?",
    "다른 색도 있나요?",
    "비누망이랑 같이 써도 될까요?",
    "향마다 모양도 다른가 봐요",
  ],
  toothpaste: [
    "민트 향이 강한 편인가요?",
    "뚜껑은 돌려서 여나요?",
    "한 번에 얼마나 짜면 될까요?",
    "제형도 가까이서 볼 수 있나요?",
    "한 통에 몇 그램인가요?",
    "성분 설명 한 번 더 부탁드려요",
    "치약 색이 궁금했어요",
  ],
};

const reactions = [
  "안녕하세요! 지금 들어왔어요",
  "잘 보여요 👋",
  "방금 그 부분 궁금했는데!",
  "설명 감사합니다",
  "두 분 호흡이 좋네요",
  "조금만 더 가까이 보여주세요",
  "저도 그게 궁금해요",
  "오늘 처음 왔어요",
];

// 혼자 진행하는 방송에는 두 사람에게 하는 말을 넣지 않는다.
const reactionsTo = ({ own }: DemoChannel) =>
  own ? reactions.filter((text) => !text.startsWith("두 분")) : reactions;

type Message = { time: number; viewer: number; text: string };

// 동시에 채널을 열어도 질문과 답이 같은 박자로 나오지 않게 한다.
const interval = { desk: 7500, set: 8200, soap: 6700, toothpaste: 9400 };

function example(channel: DemoChannel, step: number): Message {
  const list = step % 2 ? questions[channel.id] : reactionsTo(channel);
  return {
    time: step * interval[channel.id],
    viewer: step % viewers.length,
    text: list[Math.floor(step / 2) % list.length],
  };
}

/** 채널을 떠나면 사라지는 예시 대화. 서버의 시청·채팅·좋아요와 연결하지 않는다. */
export function DemoChat({
  channel,
  playing,
  overlaySize,
}: {
  channel: DemoChannel;
  playing: boolean;
  overlaySize?: string;
}) {
  const list = useRef<HTMLUListElement>(null);
  const follow = useRef(true);
  const viewport = useRef({ width: 0, height: 0 });
  const [liked, setLiked] = useState(false);
  const [draft, setDraft] = useState("");
  const period = interval[channel.id];
  const [messages, setMessages] = useState(() => {
    const current = Math.floor(Date.now() / period);
    return Array.from({ length: 12 }, (_, i) =>
      example(channel, current - 11 + i),
    );
  });

  useEffect(() => {
    if (!playing) return;
    const timer = window.setInterval(() => {
      if (document.hidden) return;
      const next = example(channel, Math.floor(Date.now() / period));
      setMessages((items) =>
        items.at(-1)!.time >= next.time ? items : [...items.slice(-49), next],
      );
    }, 1000);
    return () => clearInterval(timer);
  }, [channel, playing, period]);

  useLayoutEffect(() => {
    const el = list.current;
    if (el && follow.current) el.scrollTop = el.scrollHeight;
  }, [messages, overlaySize]);

  useEffect(() => {
    const el = list.current;
    if (!el) return;
    const observer = new ResizeObserver(() => {
      viewport.current = { width: el.clientWidth, height: el.clientHeight };
      if (follow.current) el.scrollTop = el.scrollHeight;
    });
    observer.observe(el);
    return () => observer.disconnect();
  }, []);

  return (
    <>
      <div className="flex shrink-0 items-center justify-between gap-2 px-3 py-2 wide:px-5 wide:py-4">
        <h2 className="text-title-16 font-extrabold wide:text-heading-20">
          모의 채팅
        </h2>
        <p className="text-caption-13 font-medium text-gray-500">
          나에게만 보여요
        </p>
      </div>
      <ul
        ref={list}
        aria-live="polite"
        aria-relevant="additions"
        aria-label="모의 채팅 내역"
        tabIndex={0}
        className="min-h-0 flex-1 space-y-2.5 overflow-y-auto overscroll-contain px-3 py-1.5 focus-visible:outline-brand-600 wide:space-y-4 wide:px-5"
        onScroll={({ currentTarget: el }) => {
          // 창 크기가 바뀌며 발생한 스크롤은 지난 대화를 보려는 동작이 아니다.
          if (
            el.clientWidth !== viewport.current.width ||
            el.clientHeight !== viewport.current.height
          )
            return;
          follow.current =
            el.scrollHeight - el.scrollTop - el.clientHeight < 40;
        }}
      >
        {messages.map(({ text, time, viewer }) => {
          const [name, color] = viewers[viewer] ?? ["나", "bg-leaf"];
          return (
            <li
              key={time}
              data-own={viewer === -1 || undefined}
              className="flex gap-2 text-body-14 wide:gap-3"
            >
              <span
                aria-hidden
                className={`chat-avatar grid size-7 shrink-0 place-items-center wide:size-8 rounded-full text-caption-13 font-extrabold text-white ${color}`}
              >
                {name[0]}
              </span>
              <div className="min-w-0 flex-1">
                <strong className="mr-2 text-caption-13 font-extrabold text-gray-900 wide:block">
                  {name}
                </strong>
                <span className="wrap-anywhere wide:block wide:text-body-15">
                  {text}
                </span>
              </div>
            </li>
          );
        })}
      </ul>
      <form
        className="flex shrink-0 items-center gap-2 border-t border-gray-200 p-2 sm:p-3 wide:p-4"
        onSubmit={(event) => {
          event.preventDefault();
          const text = draft.trim();
          if (!text) return;
          const time = Date.now();
          follow.current = true;
          setMessages((items) => [
            ...items.slice(-49),
            // 브라우저가 시각을 반올림해도 연달아 보낸 두 글의 키가 겹치지 않게 한다.
            { time: Math.max(time, items.at(-1)!.time + 1), viewer: -1, text },
          ]);
          setDraft("");
        }}
      >
        <div className="flex flex-1 min-w-0 rounded-xl bg-gray-100 focus-within:ring-2 focus-within:ring-brand-600">
          <input
            aria-label="모의 채팅 입력"
            placeholder="나에게만 보이는 채팅"
            value={draft}
            maxLength={200}
            className="min-w-0 flex-1 pl-3 text-title-16 placeholder:text-gray-500 focus:outline-none"
            onChange={(e) => setDraft(e.target.value)}
          />
          <button
            aria-label="모의 채팅 보내기"
            disabled={!draft.trim()}
            className={`grid size-11 place-items-center rounded-xl text-brand-600 disabled:text-gray-400 ${FOCUS}`}
          >
            <SendIcon className="size-5" />
          </button>
        </div>
        <button
          type="button"
          aria-label="모의 좋아요"
          aria-pressed={liked}
          onClick={() => setLiked(!liked)}
          className={`demo-like grid size-11 place-items-center rounded-full bg-gray-100 text-signal motion-safe:transition-transform active:scale-90 ${FOCUS}`}
        >
          {liked ? <HeartFilledIcon /> : <HeartIcon />}
        </button>
      </form>
    </>
  );
}
