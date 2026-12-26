import { type MouseEvent, type ReactNode, useSyncExternalStore } from "react";

const MOVED = "app:moved";

/** 화면을 새로 받지 않고 주소만 바꾼다. 우리 사이트 안의 주소만 받는다. */
export function navigate(to: string) {
  history.pushState(null, "", to);
  window.dispatchEvent(new Event(MOVED));
  window.scrollTo(0, 0);
}

export function usePath() {
  return useSyncExternalStore(subscribe, () => location.pathname);
}

type LinkProps = { to: string; className?: string; children: ReactNode };

export function Link({ to, className, children }: LinkProps) {
  const move = (event: MouseEvent) => {
    // 새 탭으로 열기는 브라우저에 맡긴다.
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.button) {
      return;
    }
    event.preventDefault();
    navigate(to);
  };
  return (
    <a href={to} onClick={move} className={className}>
      {children}
    </a>
  );
}

function subscribe(onMove: () => void) {
  window.addEventListener("popstate", onMove);
  window.addEventListener(MOVED, onMove);
  return () => {
    window.removeEventListener("popstate", onMove);
    window.removeEventListener(MOVED, onMove);
  };
}
