import { useEffect, useState } from "react";
import { createPortal } from "react-dom";

/** 인터넷이 돌아왔다는 신호와 방송 구독이 다시 이어진 신호를 구분한다. */
export function ConnectionNotice() {
  const [message, setMessage] = useState("");
  useEffect(() => {
    let offline = navigator.onLine === false;
    let timer: number | undefined;
    const clear = () => {
      window.clearTimeout(timer);
      setMessage("");
    };
    const show = (text: string) => {
      window.clearTimeout(timer);
      setMessage(text);
      timer = window.setTimeout(clear, 3000);
    };
    const lost = () => {
      offline = true;
      clear();
    };
    const back = () => {
      if (offline) show("인터넷에 다시 연결됐어요.");
      offline = false;
    };
    const restored = () => {
      if (!offline) show("방송 소식이 다시 연결됐어요.");
    };
    window.addEventListener("offline", lost);
    window.addEventListener("online", back);
    window.addEventListener("salgu:live-restored", restored);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener("offline", lost);
      window.removeEventListener("online", back);
      window.removeEventListener("salgu:live-restored", restored);
    };
  }, []);
  if (!message) return null;
  return createPortal(
    <p
      className="pointer-events-none fixed inset-x-3 top-[max(1rem,env(safe-area-inset-top))] z-50 mx-auto w-fit max-w-[calc(100vw-1.5rem)] rounded-full bg-gray-900 px-4 py-3 text-center text-body-14 font-semibold break-keep text-white shadow-float"
      role="status"
    >
      {message}
    </p>,
    document.fullscreenElement ?? document.body,
  );
}
