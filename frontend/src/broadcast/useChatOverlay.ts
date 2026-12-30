import { type CSSProperties, useEffect, useState } from "react";

type Preferences = {
  enabled: boolean;
  side: "left" | "right";
  size: "small" | "medium" | "large";
  opacity: number;
};
const KEY = "salgu.viewer.chatOverlay";
const defaults: Preferences = {
  enabled: false,
  side: "left",
  size: "medium",
  opacity: 65,
};
const sizes = { small: "0.875rem", medium: "1rem", large: "1.175rem" };

function readPreferences(): Preferences {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) ?? "null");
    if (!saved || typeof saved !== "object") return defaults;
    return {
      enabled: saved.enabled === true,
      side: saved.side === "right" ? "right" : "left",
      size:
        saved.size === "large" || saved.size === "small"
          ? saved.size
          : "medium",
      opacity:
        typeof saved.opacity === "number" &&
        saved.opacity >= 0 &&
        saved.opacity <= 100
          ? saved.opacity
          : defaults.opacity,
    };
  } catch {
    // 저장소를 제한한 환경에서도 이번 방송에서는 설정을 바꿀 수 있다.
    return defaults;
  }
}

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
      localStorage.setItem(KEY, JSON.stringify(updated));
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
