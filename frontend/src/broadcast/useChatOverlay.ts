import { type CSSProperties, useEffect, useState } from "react";
import {
  CHAT_OVERLAY_KEY,
  readPreferences,
  type Preferences,
} from "./chatPreferences";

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

  function change(next: Partial<Preferences>) {
    const updated = { ...settings, ...next };
    setSettings(updated);
    try {
      localStorage.setItem(CHAT_OVERLAY_KEY, JSON.stringify(updated));
    } catch {
      // 채팅 내용은 저장하지 않는다. 저장소가 없어도 현재 선택은 유지한다.
    }
  }

  const active = wide && settings.enabled;
  const style = {
    "--chat-size": sizes[settings.size],
    "--chat-opacity": settings.opacity + "%",
  } as CSSProperties;
  return { active, wide, settings, change, style };
}
