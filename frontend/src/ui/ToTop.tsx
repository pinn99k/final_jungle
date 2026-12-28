import { type MouseEvent, useSyncExternalStore } from "react";
import { UpIcon } from "./icons";
import { FOCUS } from "./parts";

const subscribe = (onChange: () => void) => {
  window.addEventListener("scroll", onChange, { passive: true });
  return () => window.removeEventListener("scroll", onChange);
};
/** 화면 하나만큼 내려간 뒤에만 보인다. */
const isFar = () => window.scrollY > window.innerHeight;

/** 길게 이어지는 목록에서 맨 위로 돌아가는 버튼. */
export function ToTop() {
  const far = useSyncExternalStore(subscribe, isFar);
  if (!far) return null;

  const goUp = ({ detail }: MouseEvent) => {
    const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
    window.scrollTo({ top: 0, behavior: calm ? "instant" : "smooth" });
    // 버튼은 곧 사라진다. 키보드로 눌렀으면(detail이 0) 초점도 맨 위에서 이어지게 상단 바의 첫 링크로 보낸다.
    // 상단 바 안에는 닫혀 있는 카테고리 판도 있다. 그 안의 링크는 초점을 받지 못한다.
    if (detail === 0) {
      document
        .querySelector<HTMLElement>("header a:not(dialog *)")
        ?.focus({ preventScroll: true });
    }
  };
  return (
    <button
      type="button"
      onClick={goUp}
      className={`fixed right-4 bottom-6 z-10 flex size-12 items-center justify-center rounded-full border border-gray-200 bg-white shadow-float hover:bg-gray-100 md:right-8 ${FOCUS}`}
    >
      <UpIcon />
      <span className="sr-only">맨 위로</span>
    </button>
  );
}
