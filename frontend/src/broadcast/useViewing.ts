import { useEffect, type RefObject } from "react";
import { signalViewing } from "../api/broadcasts";

const SIGNAL_MS = 5000;

/** 시청 구간과 상품 누름이 같은 사람으로 세도록 함께 쓰는 번호. 저장소가 막히면 던진다. */
export function visitorFor(id: number) {
  const key = `broadcast-visitor:${id}`;
  const saved = localStorage.getItem(key);
  if (saved) return saved;
  const visitor = crypto.randomUUID();
  localStorage.setItem(key, visitor);
  return visitor;
}

/** 검색 미리보기에는 방송 번호를 넘기지 않는다. */
export function useViewing(
  video: RefObject<HTMLVideoElement | null>,
  id?: number,
) {
  useEffect(() => {
    const element = video.current;
    if (!id || !element) return;
    let visitor: string;
    try {
      visitor = visitorFor(id);
    } catch {
      // 저장소가 막혔다고 매번 새 사람으로 세거나 영상 재생을 막지 않는다.
      console.warn("브라우저에 시청 번호를 저장하지 못했어요.");
      return;
    }

    let playback: string | undefined;
    let timer: number | undefined;
    const send = (key: string, watching: boolean) => {
      void signalViewing(id, visitor, key, watching).catch(() => {
        console.warn("시청 상태를 보내지 못했어요.");
      });
    };
    const leave = () => {
      if (!playback) return;
      window.clearInterval(timer);
      send(playback, false);
      playback = undefined;
    };
    const sync = () => {
      if (
        document.hidden ||
        element.paused ||
        element.ended ||
        element.readyState < HTMLMediaElement.HAVE_CURRENT_DATA
      ) {
        leave();
        return;
      }
      if (playback) return;
      const key = crypto.randomUUID();
      playback = key;
      send(key, true);
      timer = window.setInterval(() => send(key, true), SIGNAL_MS);
    };
    const stops = ["waiting", "pause", "ended", "emptied", "error"];
    stops.forEach((name) => element.addEventListener(name, leave));
    element.addEventListener("playing", sync);
    document.addEventListener("visibilitychange", sync);
    window.addEventListener("pagehide", leave);
    window.addEventListener("pageshow", sync);
    sync();
    return () => {
      stops.forEach((name) => element.removeEventListener(name, leave));
      element.removeEventListener("playing", sync);
      document.removeEventListener("visibilitychange", sync);
      window.removeEventListener("pagehide", leave);
      window.removeEventListener("pageshow", sync);
      leave();
    };
  }, [id, video]);
}
