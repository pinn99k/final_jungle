import { type ReactNode, useEffect, useRef, useState } from "react";
import { PlayIcon } from "../ui/icons";
import { LivePlayer } from "./LivePlayer";
import { newTimeLeft, type TimeLeft } from "./timeLeft";

/**
 * 들어가지 않은 방송을 소리 없이 잠깐 튼다. 다 틀거나 화면이 가려지면 마지막 장면을 그림으로
 * 남기고 재생기를 지운다. 멈추기만 하면 영상을 계속 받아 요금이 나갈 수 있다.
 */
export function Preview({
  url,
  sound,
  timeLeft,
  children,
}: {
  url: string;
  /** 없으면 나타날 때마다 처음부터 센다. */
  timeLeft?: TimeLeft;
  /** 소리를 켜는 버튼을 둔다. 카드 전체가 링크인 곳에서는 쓰지 않는다. */
  sound?: boolean;
  /** 멈춘 장면 위에 놓을 것. */
  children: ReactNode;
}) {
  const video = useRef<HTMLVideoElement>(null);
  const still = useRef<HTMLCanvasElement>(null);
  const [own] = useState(newTimeLeft);
  const left = timeLeft ?? own;
  const [muted, setMuted] = useState(true);
  const [state, setState] = useState<"none" | "playing" | "stopped">("none");

  useEffect(() => {
    let since = 0;
    let timer: number | undefined;
    const stop = () => {
      clearTimeout(timer);
      left.current -= Date.now() - since;
      since = 0;
      setState(keepFrame(video.current, still.current) ? "stopped" : "none");
    };
    const sync = () => {
      if (since && document.hidden) stop();
      if (since || document.hidden || left.current <= 0) return;
      since = Date.now();
      timer = window.setTimeout(stop, left.current);
      setState("playing");
    };
    sync();
    document.addEventListener("visibilitychange", sync);
    return () => {
      clearTimeout(timer);
      if (since) left.current -= Date.now() - since;
      document.removeEventListener("visibilitychange", sync);
    };
  }, [left]);

  return (
    <>
      <canvas
        ref={still}
        className="absolute inset-0 size-full object-cover sm:max-lg:object-contain"
      />
      {state === "playing" && (
        <LivePlayer
          ref={video}
          preview={!sound}
          url={url}
          muted={muted}
          onMute={setMuted}
        />
      )}
      {state === "stopped" && children}
    </>
  );
}

/** 멈춘 장면이라는 표시. 없으면 방송이 끊긴 것처럼 보인다. */
export function PlayMark() {
  return (
    <span className="absolute inset-0 m-auto flex size-14 items-center justify-center rounded-full bg-black/50 text-white">
      <PlayIcon />
    </span>
  );
}

/** 지금 보이는 장면을 그린다. 아직 나온 영상이 없으면 그리지 않아 뒤에 깔린 것이 보인다. */
function keepFrame(
  video: HTMLVideoElement | null,
  canvas: HTMLCanvasElement | null,
) {
  if (!canvas || !video || video.readyState < video.HAVE_CURRENT_DATA) {
    return false;
  }
  canvas.width = video.videoWidth;
  canvas.height = video.videoHeight;
  canvas.getContext("2d")?.drawImage(video, 0, 0);
  return true;
}
