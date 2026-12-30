import { type CSSProperties, useEffect, useRef, useState } from "react";
import {
  CHAT_OVERLAY_KEY,
  readPreferences,
  type Preferences,
} from "./chatPreferences.ts";

const sizes = { small: "0.875rem", medium: "1rem", large: "1.175rem" };

/** 창을 줄이면 휴대폰의 원래 배치를 쓰고, 다시 넓히면 마지막 선택을 복원한다. */
export function useChatOverlay(desktop: string) {
  const [query] = useState(() => matchMedia(desktop));
  const [wide, setWide] = useState(query.matches);
  const [settings, setSettings] = useState(readPreferences);
  useEffect(() => {
    const resize = () => setWide(query.matches);
    query.addEventListener("change", resize);
    return () => query.removeEventListener("change", resize);
  }, [query]);

  const edited = useRef(false);
  function change(next: Partial<Preferences>) {
    edited.current = true;
    setSettings((current) => ({ ...current, ...next }));
  }

  // 한 번에 여러 설정을 바꿔도 마지막으로 화면에 반영된 값만 저장한다.
  useEffect(() => {
    if (!edited.current) return;
    try {
      localStorage.setItem(CHAT_OVERLAY_KEY, JSON.stringify(settings));
    } catch {
      // 채팅 내용은 저장하지 않는다. 저장소가 없어도 현재 선택은 유지한다.
    }
  }, [settings]);

  const active = wide && settings.enabled;
  const style = {
    "--chat-size": sizes[settings.size],
    "--chat-opacity": settings.opacity + "%",
  } as CSSProperties;
  return { active, wide, settings, change, style };
}
