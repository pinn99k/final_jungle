import { useCallback, useEffect, useRef, useState } from "react";

type ProductScreen = { restore: () => void };
export type ExpandProduct = (
  restore: () => void,
  pinching: boolean,
) => (() => void) | undefined;

function exit(element: HTMLElement | null) {
  if (element && document.fullscreenElement === element)
    void document
      .exitFullscreen()
      .catch(() => console.warn("브라우저 전체 화면을 닫지 못했어요."));
}

// 두 손가락을 움직이는 동안에는 창을 먼저 채운다. 브라우저 전체 화면은 손을 뗄 때 요청한다.
function portraitOnRelease(element: HTMLElement, pinching: boolean) {
  const controller = new AbortController();
  const { signal } = controller;
  const open = async () => {
    if (
      !document.fullscreenEnabled ||
      !element.requestFullscreen ||
      document.fullscreenElement
    )
      return;
    try {
      await element.requestFullscreen({ navigationUI: "hide" });
    } catch {
      console.info("브라우저 창 안에서 상품을 크게 보여 줍니다.");
      return;
    }
    // 요청이 처리되기 전에 축소하거나 소개 상품이 바뀌었을 수 있다.
    if (signal.aborted) return exit(element);
    if (document.fullscreenElement !== element) return;
    const orientation = screen.orientation as ScreenOrientation & {
      lock?: (direction: "portrait") => Promise<void>;
    };
    try {
      await orientation?.lock?.("portrait");
    } catch {
      console.info("기기 방향에 맞춰 상품을 표시합니다.");
    }
  };
  if (pinching) {
    element.addEventListener("touchend", open, { once: true, signal });
    element.addEventListener("touchcancel", () => controller.abort(), {
      once: true,
      signal,
    });
  } else if (navigator.userActivation?.isActive) {
    // 모델을 기다리다 손을 뗀 경우, 다음 버튼 조작에서 뒤늦게 전체 화면을 열지 않는다.
    void open();
  }
  return () => {
    controller.abort();
    // 전체 화면을 나가면 브라우저가 화면 방향 잠금도 해제한다.
    exit(element);
  };
}

/** 전체 화면이 막힌 브라우저에서는 같은 요소로 창만 채운다. 영상과 채팅은 다시 열지 않는다. */
export function useFullscreen(available: boolean) {
  const root = useRef<HTMLDivElement>(null);
  const [mode, setMode] = useState<"manual" | ProductScreen>();
  if (!available && mode) setMode(undefined);
  const full = !!mode && available;
  const product = mode && mode !== "manual" ? mode : undefined;
  const close = useCallback(() => {
    setMode(undefined);
    if (product) product.restore();
    else exit(root.current);
  }, [product]);
  const toggle = () => {
    if (full) return close();
    const element = root.current;
    if (!element || !available) return;
    setMode("manual");
    if (document.fullscreenEnabled && element.requestFullscreen)
      void element
        .requestFullscreen()
        .catch(() => console.info("브라우저 창 안에서 화면을 채웁니다."));
  };

  const expandProduct = useCallback<ExpandProduct>((restore, pinching) => {
    const element = root.current;
    if (!element) return;
    const session = { restore };
    setMode(session);
    const release = portraitOnRelease(element, pinching);
    return () => {
      release();
      setMode((current) => (current === session ? undefined : current));
    };
  }, []);

  useEffect(() => {
    if (!available) {
      exit(root.current);
      return;
    }
    if (!full) return;
    const changed = () => {
      if (document.fullscreenElement !== root.current) close();
    };
    const escape = (e: KeyboardEvent) => {
      if (
        e.key === "Escape" &&
        !e.defaultPrevented &&
        !document.querySelector("dialog[open]")
      )
        close();
    };
    // 창 안에서만 커진 경우에도 안드로이드 뒤로 가기 한 번으로 방송에 복귀한다.
    const watcher =
      product && typeof CloseWatcher !== "undefined"
        ? new CloseWatcher()
        : undefined;
    watcher?.addEventListener("close", close);
    document.addEventListener("fullscreenchange", changed);
    window.addEventListener("keydown", escape);
    return () => {
      watcher?.destroy();
      document.removeEventListener("fullscreenchange", changed);
      window.removeEventListener("keydown", escape);
    };
  }, [full, available, close, product]);
  return {
    root,
    full,
    toggle,
    product: !!product,
    expandProduct: available && mode !== "manual" ? expandProduct : undefined,
  };
}
