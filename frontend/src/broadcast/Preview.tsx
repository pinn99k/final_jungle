import { type ReactNode, useEffect, useRef, useState } from "react";
import { PlayIcon } from "../ui/icons";
import { LivePlayer } from "./LivePlayer";

/** 보는 사람마다 영상 요금이 나가므로, 켜 두고 떠나도 이만큼만 튼다. */
const PREVIEW_MS = 30_000;

/**
 * 들어가지 않은 방송을 소리 없이 잠깐 튼다. 다 틀거나 화면이 가려지면 마지막 장면을 그림으로
 * 남기고 재생기를 지운다. 멈추기만 하면 영상을 계속 받아 요금이 나갈 수 있다.
 */
export function Preview({
  url,
  sound,
  children,
}: {
  url: string;
  /** 소리를 켜는 버튼을 둔다. 카드 전체가 링크인 곳에서는 쓰지 않는다. */
  sound?: boolean;
  /** 멈춘 장면 위에 놓을 것. */
  children: ReactNode;
}) {
  const video = useRef<HTMLVideoElement>(null);
  const still = useRef<HTMLCanvasElement>(null);
  const left = useRef(PREVIEW_MS);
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
      document.removeEventListener("visibilitychange", sync);
    };
  }, []);

  return (
    <>
      <canvas
        ref={still}
        hidden={state !== "stopped"}
        data-state={state === "stopped" ? "stopped" : undefined}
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
    <span className="absolute inset-0 m-auto flex size-14 items-center justify-center rounded-full bg-brand-500 text-gray-900">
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
