export type Preferences = {
  enabled: boolean;
  side: "left" | "right";
  size: "small" | "medium" | "large";
  opacity: number;
};
export const CHAT_OVERLAY_KEY = "salgu.viewer.chatOverlay";
const defaults: Preferences = {
  enabled: false,
  side: "left",
  size: "medium",
  opacity: 65,
};

export function readPreferences(
  read = () => localStorage.getItem(CHAT_OVERLAY_KEY),
): Preferences {
  try {
    const saved = JSON.parse(read() ?? "null");
    if (!saved || typeof saved !== "object" || Array.isArray(saved))
      return defaults;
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
