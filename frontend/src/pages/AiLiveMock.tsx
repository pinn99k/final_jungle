import { useEffect, useRef, useState } from "react";
import { won } from "../ui/format";
import {
  ExpandIcon,
  HeartIcon,
  RefreshIcon,
  SendIcon,
  SpeakerIcon,
} from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";

const ITEMS = [
  ["회전 의자", 164000, "350", "너른채움 리브 패브릭 회전 의자 그레이"],
  [
    "선반 책상",
    148500,
    "51riTbyLN6L",
    "너른채움 선반 달린 헤어핀 다리 책상 113cm",
  ],
  ["원형 식탁", 386000, "328", "너른채움 높이 조절 느릅나무 원형 식탁 90cm"],
  ["무지 노트", 9800, "91DHOv07HDL", "사각문방 하드커버 무지 노트 240쪽 블랙"],
  ["요가매트", 26900, "81cEVFWnZ4L", "별마당야영 두꺼운 요가매트 13mm"],
  ["덤벨 세트", 82000, "1859", "별마당야영 중량 조절 덤벨 세트 17kg"],
] as const;
const INTRO = 2;
const CHAT = [
  ["여름밤", "bg-leaf", "안녕하세요 지금 들어왔어요"],
  ["모모", "bg-plum", "식탁 높이는 어떻게 바꿔요?"],
  [
    "살구",
    "",
    "가운데 기둥을 손으로 돌리면 돼요. 62cm에서 87cm까지 맞출 수 있어요.",
    "등록된 상품 설명",
  ],
  ["보름달", "bg-gray-500", "의자도 같이 오나요?"],
  [
    "살구",
    "",
    "의자는 함께 오지 않아요. 식탁 한 개만 보내 드려요.",
    "등록된 상품 설명",
  ],
  ["산책중", "bg-moss", "상판 무늬 예쁘네요"],
];
type T = { turn(): void; zoom(k: number): void; reset(): void };
const load = (path: string) =>
  import(/* @vite-ignore */ location.origin + path);

export function AiLiveMock() {
  const [picked, pick] = useState<number>(INTRO);
  const hostRef = useRef<HTMLCanvasElement>(null);
  const tableRef = useRef<HTMLCanvasElement>(null);
  const model = useRef<T>(undefined);
  useEffect(() => {
    void load("/mock/table.js").then(
      (m) => (model.current = m.table(tableRef.current)),
    );
    void load("/mock/host3d.js").then(async ({ Host }) => {
      const c = hostRef.current!;
      const h = new Host(c, { pixelRatio: devicePixelRatio });
      h.lift = 0.27;
      await h.load("/mock/host_2.glb");
      h.resize(c.clientWidth, c.clientHeight);
      h.frame(1.0);
      new ResizeObserver(() => {
        h.resize(c.clientWidth, c.clientHeight);
      }).observe(c);
      let last = performance.now();
      const tick = (now: number) => {
        requestAnimationFrame(tick);
        h.update(Math.min(0.05, (now - last) / 1000), null);
        h.draw();
        last = now;
      };
      requestAnimationFrame(tick);
      document.body.dataset.ready = "1";
    });
  }, []);
  const [, price, photo, name] = ITEMS[picked];
  const plate = "rounded-lg bg-white/95 text-gray-900";
  return (
    <div className="grid h-full grid-cols-[minmax(0,1fr)_384px] gap-4 p-4 max-lg:h-auto max-lg:grid-cols-[minmax(0,1fr)] max-lg:gap-0 max-lg:p-0">
      <div className="grid min-w-0 grid-cols-[minmax(0,1fr)] content-start gap-3">
        <section className="relative aspect-video overflow-hidden rounded-xl bg-brand-100 max-lg:aspect-[5/4] max-lg:rounded-none">
          <div className="absolute inset-x-0 bottom-0 h-[19%] bg-brand-400/60" />
          <div className="absolute inset-y-0 left-0 w-[54%]">
            <canvas
              ref={tableRef}
              aria-label="원형 식탁 3D"
              className={`size-full cursor-grab touch-pan-y ${picked === INTRO ? "" : "invisible"}`}
            />
            {picked !== INTRO && (
              <img
                src={`/mock/${photo}.jpg`}
                alt=""
                className="absolute inset-[16%_18%_20%] size-[64%] rounded-xl bg-white object-contain"
              />
            )}
          </div>
          <canvas
            ref={hostRef}
            aria-label="진행자"
            className="pointer-events-none absolute inset-y-0 right-0 h-full w-[50%]"
          />
          <div className="absolute top-4 left-4 flex gap-2 text-body-14 font-bold">
            <span className="rounded-md bg-signal px-2.5 py-1 text-white">
              방송 중
            </span>
            <span className="rounded-md bg-white/95 px-2.5 py-1">
              AI가 진행해요
            </span>
          </div>
          <div className="absolute top-3 right-3 flex gap-2">
            <button
              aria-label="소리 끄기"
              className={`grid size-11 place-items-center ${plate} ${FOCUS}`}
            >
              <SpeakerIcon />
            </button>
            <button
              aria-label="크게 보기"
              className={`grid size-11 place-items-center ${plate} ${FOCUS}`}
            >
              <ExpandIcon />
            </button>
          </div>
          <div className="absolute bottom-4 left-[27%] flex -translate-x-1/2 items-center gap-1 max-lg:bottom-2">
            <span className={`flex items-center ${plate}`}>
              <button
                aria-label="작게"
                onClick={() => model.current?.zoom(0.87)}
                className={`size-11 text-heading-20 ${FOCUS}`}
              >
                −
              </button>
              <button
                aria-label="크게"
                onClick={() => model.current?.zoom(1.15)}
                className={`size-11 text-heading-20 ${FOCUS}`}
              >
                +
              </button>
              <button
                aria-label="처음 모습으로"
                onClick={() => model.current?.reset()}
                className={`grid size-11 place-items-center ${FOCUS}`}
              >
                <RefreshIcon className="size-5" />
              </button>
            </span>
            <span className="ml-2 text-body-14 font-semibold whitespace-nowrap max-lg:hidden">
              상품을 끌어서 돌려 보세요
            </span>
          </div>
          <p
            className={`absolute right-4 bottom-4 max-w-[43%] px-4 py-2.5 text-title-16 font-semibold break-keep max-lg:hidden ${plate}`}
          >
            가운데 기둥을 돌리면 높이가 바뀌어요.
          </p>
        </section>
        <div className="flex h-20 items-center gap-3 rounded-xl border border-gray-200 bg-white px-4 max-lg:mx-3">
          <img
            src={`/mock/${photo}.jpg`}
            alt=""
            className="size-15 rounded-lg object-contain"
          />
          <div className="min-w-0 flex-1">
            <p className="text-caption-12 font-extrabold text-brand-600">
              {picked === INTRO ? "지금 소개 중" : "내가 보는 상품"}
            </p>
            <p className="truncate text-title-16 font-bold">{name}</p>
            <p className="text-heading-20 font-extrabold tabular-nums">
              {won(price)}
            </p>
          </div>
          <Button className="min-h-14 min-w-36 max-lg:min-w-20">구매</Button>
        </div>
        <section className="max-lg:px-3">
          <div className="mb-2 flex min-h-9 items-center justify-between gap-3">
            <h1 className="truncate text-heading-20 font-extrabold">
              오늘의 상품 <span className="text-brand-600">6</span>
            </h1>
            <span className="flex items-center gap-1.5 text-body-14 font-bold">
              <HeartIcon className="size-5" />
              좋아요 128
            </span>
          </div>
          <ul className="grid grid-cols-6 gap-2 max-lg:grid-cols-2">
            {ITEMS.map(([short, cost, img], i) => (
              <li key={short}>
                <button
                  aria-pressed={i === picked}
                  onClick={() => pick(i)}
                  className={`flex h-19 w-full items-center gap-2.5 rounded-xl border px-2 text-left ${FOCUS} ${i === picked ? "border-brand-600 bg-brand-50" : "border-gray-200 bg-white hover:bg-gray-50"}`}
                >
                  <img
                    src={`/mock/${img}.jpg`}
                    alt=""
                    className="size-14 shrink-0 rounded-lg bg-white object-contain"
                  />
                  <span className="min-w-0">
                    <span className="block truncate text-body-14 font-bold">
                      {short}
                    </span>
                    <span className="block text-caption-13 text-gray-500 tabular-nums">
                      {won(cost)}
                    </span>
                    {i === INTRO && (
                      <span className="block text-caption-12 font-bold text-brand-600">
                        소개 중
                      </span>
                    )}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        </section>
      </div>
      <aside className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-gray-200 bg-white max-lg:m-3 max-lg:h-120">
        <div className="flex min-h-16 shrink-0 items-center gap-3 border-b border-gray-200 px-4">
          <span className="grid size-10 place-items-center rounded-full bg-brand-500 text-title-16 font-extrabold">
            살
          </span>
          <h2 className="text-title-16 font-extrabold">살구에게 물어보기</h2>
        </div>
        <ul className="flex min-h-0 flex-1 flex-col justify-end gap-4 overflow-y-auto p-4">
          {CHAT.map(([who, color, text, from]) => (
            <li
              key={text}
              className={`flex gap-3 ${from ? "-mt-1 ml-11 rounded-xl bg-brand-50 p-3" : ""}`}
            >
              {!from && (
                <span
                  className={`grid size-8 shrink-0 place-items-center rounded-full text-caption-13 font-extrabold text-white ${color}`}
                >
                  {who[0]}
                </span>
              )}
              <div className="min-w-0 break-keep">
                <b
                  className={`block text-caption-13 font-extrabold ${from ? "text-brand-600" : ""}`}
                >
                  {from ? "AI 살구" : who}
                </b>
                <span className="text-body-15">{text}</span>
                {from && (
                  <span className="mt-1 block text-caption-12 text-gray-500">
                    {from}에서 찾았어요
                  </span>
                )}
              </div>
            </li>
          ))}
        </ul>
        <div className="grid shrink-0 gap-3 border-t border-gray-200 p-3">
          <div className="flex gap-2">
            {["어떻게 높여?", "뒷면 보여줘", "얼마야?"].map((q) => (
              <button
                key={q}
                className={`min-h-11 rounded-full border border-gray-300 px-3.5 text-body-14 font-semibold hover:bg-gray-100 ${FOCUS}`}
              >
                {q}
              </button>
            ))}
          </div>
          <div className="flex items-center rounded-xl bg-gray-100">
            <input
              aria-label="채팅 쓰기"
              placeholder="무엇이든 편하게 말해 보세요"
              className="min-w-0 flex-1 px-4 text-base placeholder:text-gray-500"
            />
            <button
              aria-label="보내기"
              className={`grid size-12 place-items-center text-brand-600 ${FOCUS}`}
            >
              <SendIcon className="size-5" />
            </button>
          </div>
        </div>
      </aside>
    </div>
  );
}
