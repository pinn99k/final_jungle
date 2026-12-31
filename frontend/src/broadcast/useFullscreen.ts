import { useCallback, useEffect, useRef, useState } from "react";

/** 전체 화면이 막힌 브라우저에서는 같은 요소로 창만 채운다. 영상과 채팅은 다시 열지 않는다. */
export function useFullscreen(available: boolean) {
  const root = useRef<HTMLDivElement>(null);
  const [full, setFull] = useState(false);
  if (!available && full) setFull(false);
  const exit = useCallback(() => {
    if (
      document.fullscreenElement &&
      document.fullscreenElement === root.current
    )
      void document
        .exitFullscreen()
        .catch(() => console.warn("브라우저 전체 화면을 닫지 못했어요."));
  }, []);
  const close = useCallback(() => {
    setFull(false);
    exit();
  }, [exit]);
  const toggle = () => {
    if (full) return close();
    const element = root.current;
    if (!element || !available) return;
    setFull(true);
    if (document.fullscreenEnabled && element.requestFullscreen)
      void element
        .requestFullscreen()
        .catch(() => console.info("브라우저 창 안에서 화면을 채웁니다."));
  };
  useEffect(() => {
    if (!available) {
      exit();
      return;
    }
    if (!full) return;
    const changed = () => {
      if (document.fullscreenElement !== root.current) setFull(false);
    };
    const escape = (e: KeyboardEvent) => {
      if (
        e.key === "Escape" &&
        !e.defaultPrevented &&
        !document.querySelector("dialog[open]")
      )
        close();
    };
    document.addEventListener("fullscreenchange", changed);
    window.addEventListener("keydown", escape);
    return () => {
      document.removeEventListener("fullscreenchange", changed);
      window.removeEventListener("keydown", escape);
    };
  }, [full, available, close, exit]);
  return { root, full: full && available, toggle };
}
