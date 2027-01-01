import { clearTabMemory } from "../ui/tabMemory";

/** 다른 탭에 무엇이 바뀌었다는 사실만 알린다. 값은 듣는 쪽이 서버에서 다시 읽는다. */
function tabSignal(channelName: string, storageKey: string) {
  const notify = () => {
    try {
      if (typeof BroadcastChannel !== "undefined") {
        const channel = new BroadcastChannel(channelName);
        channel.postMessage({ type: "changed" });
        channel.close();
      }
    } catch {
      // BroadcastChannel을 쓸 수 없는 환경에서는 storage 이벤트로 보조한다.
    }
    try {
      if (typeof localStorage !== "undefined") {
        localStorage.setItem(storageKey, String(Date.now()));
      }
    } catch {
      // 저장소 접근이 막힌 환경에서는 무시한다.
    }
  };

  const watch = (onChanged: () => void) => {
    let channel: BroadcastChannel | undefined;
    try {
      if (typeof BroadcastChannel !== "undefined") {
        channel = new BroadcastChannel(channelName);
        channel.onmessage = () => onChanged();
      }
    } catch {
      // BroadcastChannel을 쓸 수 없는 환경에서는 storage 이벤트만 듣는다.
    }

    const onStorage = (event: StorageEvent) => {
      if (event.key === storageKey) onChanged();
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
  };

  return { notify, watch };
}

const session = tabSignal("tcomuse-auth", "tcomuse-auth-changed");
/** 로그인이나 로그아웃으로 세션이 바뀐 사실을 다른 탭에 알린다. */
export function notifySessionChanged() {
  clearTabMemory();
  session.notify();
}
/** 다른 탭에서 로그인이나 로그아웃이 일어나면 콜백을 부른다. */
export const watchSessionChange = session.watch;

const withdrawal = tabSignal("tcomuse-withdrawn", "tcomuse-withdrawn-at");
/** 탈퇴한 사실을 다른 탭에 알린다. */
export const notifyWithdrawn = withdrawal.notify;
/** 다른 탭에서 탈퇴하면 콜백을 부른다. */
export const watchWithdrawal = withdrawal.watch;

const nickname = tabSignal("tcomuse-nickname", "tcomuse-nickname-changed");
/** 닉네임을 바꾼 사실을 모든 탭에 알린다. */
export const notifyNicknameChanged = nickname.notify;
/** 어느 탭에서든 닉네임을 바꾸면 콜백을 부른다. */
export const watchNicknameChange = nickname.watch;
