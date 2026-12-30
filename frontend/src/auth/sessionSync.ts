const CHANNEL_NAME = "tcomuse-auth";
const STORAGE_KEY = "tcomuse-auth-changed";

/** 로그인이나 로그아웃으로 세션이 바뀐 사실을 다른 탭에 알린다. */
export function notifySessionChanged() {
  try {
    if (typeof BroadcastChannel !== "undefined") {
      const channel = new BroadcastChannel(CHANNEL_NAME);
      channel.postMessage({ type: "changed" });
      channel.close();
    }
  } catch {
    // BroadcastChannel을 쓸 수 없는 환경에서는 storage 이벤트로 보조한다.
  }
  try {
    if (typeof localStorage !== "undefined") {
      localStorage.setItem(STORAGE_KEY, String(Date.now()));
    }
  } catch {
    // 저장소 접근이 막힌 환경에서는 무시한다.
  }
}

/** 다른 탭에서 로그인이나 로그아웃이 일어나면 콜백을 부른다. */
export function watchSessionChange(onChanged: () => void) {
  let channel: BroadcastChannel | undefined;
  try {
    if (typeof BroadcastChannel !== "undefined") {
      channel = new BroadcastChannel(CHANNEL_NAME);
      channel.onmessage = () => onChanged();
    }
  } catch {
    // BroadcastChannel을 쓸 수 없는 환경에서는 storage 이벤트만 듣는다.
  }

  const onStorage = (event: StorageEvent) => {
    if (event.key === STORAGE_KEY) onChanged();
  };
  if (typeof window !== "undefined") {
    window.addEventListener("storage", onStorage);
  }

  return () => {
    channel?.close();
    if (typeof window !== "undefined") {
      window.removeEventListener("storage", onStorage);
    }
  };
}
