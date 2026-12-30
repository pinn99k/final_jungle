import { type ReactNode, useEffect, useLayoutEffect, useRef } from "react";
import { FOCUS } from "./parts";
import { useDoublePress } from "./useDoublePress";

/** 띠 안에서 누르는 것. 버튼에도 링크에도 쓴다. */
export const BAR_ACTION = `inline-flex min-h-11 shrink-0 items-center rounded-lg font-bold underline ${FOCUS} focus-visible:outline-white!`;

type Props = {
  children: ReactNode;
  /** 이어서 할 일 하나. */
  action?: ReactNode;
  /** 누른 버튼이 사라졌을 때 쓴다. 키보드로 누르던 사람이 화면 맨 앞으로 돌아가지 않는다. */
  takeFocus?: boolean;
  /** 옆을 띄울 여백이 없는 자리에 놓을 때 쓴다. */
  className?: string;
};

/** 방금 한 일을 알리는 띠. 보던 것을 밀거나 가리지 않게 아래에 붙어 있다. 저절로 사라지지 않는다. */
export function Bar({
  children,
  action,
  takeFocus = false,
  className = "",
}: Props) {
  const box = useRef<HTMLDivElement>(null);
  const { changed, tooSoon } = useDoublePress();
  useLayoutEffect(changed, [changed]);
  useEffect(() => {
    if (takeFocus) box.current?.focus({ preventScroll: true });
  }, [takeFocus]);

  return (
    <div
      ref={box}
      role="status"
      tabIndex={-1}
      // 띠가 뜬 자리를 누르고 있었으면 '되돌리기'나 '보기'까지 눌린다.
      onClickCapture={(event) => {
        if (!tooSoon()) return;
        event.preventDefault();
        event.stopPropagation();
      }}
      className={`sticky bottom-4 z-10 mt-6 flex min-h-14 items-center justify-between gap-4 rounded-xl bg-gray-900 px-4 py-1 text-body-15 text-white shadow-float outline-none ${className}`}
    >
      <p className="min-w-0 break-keep wrap-anywhere">{children}</p>
      {action}
    </div>
  );
}
