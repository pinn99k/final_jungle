import { useEffect, useState } from "react";
import type { Broadcast, Sound } from "../api/broadcasts";
import { type Live, useNews } from "../live/useLive";

const NOTE_MS = 10_000;
const OFF =
  "쇼호스트가 방금 한 말을 바로잡고 있어요. 잠시 소리가 나오지 않아요.";

/** 방송의 소리가 꺼졌거나 막 다시 켜졌을 때 시청자에게 보일 한 줄. */
export function useSound(loaded: Broadcast | undefined, live: Live) {
  const [news, setNews] = useState<Sound>();
  useNews<Sound>(live, "SOUND_CHANGED", (arrived) =>
    setNews((before) =>
      before && before.version >= arrived.version ? before : arrived,
    ),
  );
  const [hidden, setHidden] = useState(0);
  useEffect(() => {
    if (!news?.note) return;
    const timer = window.setTimeout(() => setHidden(news.version), NOTE_MS);
    return () => clearTimeout(timer);
  }, [news]);

  const read = loaded?.sound;
  // 읽은 것에는 바로잡은 내용이 없으므로 같은 때의 것이면 소식을 쓴다.
  const now = read && (!news || read.version > news.version) ? read : news;
  if (now?.off) return OFF;
  return now && now.version > hidden ? now.note : null;
}
