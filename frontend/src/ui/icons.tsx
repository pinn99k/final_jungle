import { useSyncExternalStore } from "react";
import { SHAPES } from "./iconShapes";

// 미리 보기 전용. 고른 뒤에 한 벌만 남긴다.
const SETS = {
  regular: "Phosphor",
  bold: "Phosphor 굵게",
  lucide: "Lucide",
} as const;
type Set = keyof typeof SETS;
const KEY = "icon-set";
const EVENT = "icon-set-change";

const read = (): Set => {
  const asked =
    new URLSearchParams(location.search).get("icons") ??
    localStorage.getItem(KEY);
  return asked && asked in SETS ? (asked as Set) : "regular";
};
const useSet = () =>
  useSyncExternalStore((tell) => {
    window.addEventListener(EVENT, tell);
    return () => window.removeEventListener(EVENT, tell);
  }, read);

type Props = { className?: string; filled?: boolean };

const icon = (name: keyof typeof SHAPES) =>
  function Icon({ className = "size-5", filled = false }: Props) {
    const set = useSet();
    const lucide = set === "lucide";
    return (
      <svg
        viewBox={lucide ? "0 0 24 24" : "0 0 256 256"}
        fill={lucide && !filled ? "none" : "currentColor"}
        stroke={lucide ? "currentColor" : undefined}
        strokeWidth={2}
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden
        className={`shrink-0 ${className}`}
        dangerouslySetInnerHTML={{
          __html: SHAPES[name][filled && !lucide ? "fill" : set],
        }}
      />
    );
  };

export const SearchIcon = icon("Search");
export const NextIcon = icon("Next");
export const PrevIcon = icon("Prev");
export const HeartIcon = icon("Heart");
export const OrdersIcon = icon("Orders");
export const UserIcon = icon("User");
export const StudioIcon = icon("Studio");
export const TagIcon = icon("Tag");
export const SendIcon = icon("Send");
export const NoticeIcon = icon("Notice");

/** 화면 아래에 떠서 아이콘 한 벌을 바꿔 보는 단추. 미리 보기에만 있다. */
export function IconSwitch() {
  const now = useSet();
  return (
    <div className="fixed bottom-4 left-1/2 z-50 flex -translate-x-1/2 items-center gap-1 rounded-full bg-gray-900 p-1 text-white shadow-float">
      {(Object.keys(SETS) as Set[]).map((set) => (
        <button
          key={set}
          type="button"
          aria-pressed={now === set}
          onClick={() => {
            localStorage.setItem(KEY, set);
            window.dispatchEvent(new Event(EVENT));
          }}
          className="min-h-11 rounded-full px-4 text-body-14 whitespace-nowrap aria-pressed:bg-white aria-pressed:font-bold aria-pressed:text-gray-900"
        >
          {SETS[set]}
        </button>
      ))}
    </div>
  );
}
