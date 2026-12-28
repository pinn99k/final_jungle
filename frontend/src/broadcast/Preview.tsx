import { type ReactNode, useEffect, useRef, useState } from "react";
import { PlayIcon } from "../ui/icons";
import { LivePlayer } from "./LivePlayer";

/** 보는 사람마다 영상 요금이 나가므로, 켜 두고 떠나도 이만큼만 튼다. */
const PREVIEW_MS = 30_000;

/** 영상 주소마다 더 틀 수 있는 시간과 멈춘 장면. */
export type Played = Map<
  string,
  { left: number; frame: HTMLCanvasElement | null }
>;

/**
 * 들어가지 않은 방송을 소리 없이 잠깐 튼다. 다 틀거나 화면이 가려지면 마지막 장면을 그림으로
 * 남기고 재생기를 지운다. 멈추기만 하면 영상을 계속 받아 요금이 나갈 수 있다.
 */
export function Preview({
  url,
  played: given,
  sound,
  children,
}: {
  url: string;
  /** 여러 방송을 바꿔 가며 틀 때 부모가 들고 있는다. 돌아온 방송을 처음부터 다시 틀지 않게 한다. */
  played?: Played;
  /** 소리를 켜는 버튼을 둔다. 카드 전체가 링크인 곳에서는 쓰지 않는다. */
  sound?: boolean;
  /** 멈춘 장면 위에 놓을 것. */
  children: ReactNode;
}) {
  const video = useRef<HTMLVideoElement>(null);
  const still = useRef<HTMLCanvasElement>(null);
  const [own] = useState<Played>(() => new Map());
  const played = given ?? own;
  const [muted, setMuted] = useState(true);
  const [state, setState] = useState<"none" | "playing" | "stopped">(() =>
    played.get(url)?.frame ? "stopped" : "none",
  );

  useEffect(() => {
    let { left, frame } = played.get(url) ?? { left: PREVIEW_MS, frame: null };
    let since = 0;
    let timer: number | undefined;
    const pause = () => {
      clearTimeout(timer);
      if (since) left -= Date.now() - since;
      since = 0;
      played.set(url, { left, frame });
    };
    const stop = () => {
      if (keepFrame(video.current, still.current)) frame = still.current;
      pause();
      setState(frame ? "stopped" : "none");
    };
    const sync = () => {
      if (since && document.hidden) stop();
      if (since || document.hidden || left <= 0) return;
      since = Date.now();
      timer = window.setTimeout(stop, left);
      setState("playing");
    };
    if (frame) copy(frame, frame.width, frame.height, still.current);
    sync();
    document.addEventListener("visibilitychange", sync);
    return () => {
      pause();
      document.removeEventListener("visibilitychange", sync);
    };
  }, [url, played]);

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
  copy(video, video.videoWidth, video.videoHeight, canvas);
  return true;
}

function copy(
  from: CanvasImageSource,
  width: number,
  height: number,
  to: HTMLCanvasElement | null,
) {
  if (!to) return;
  to.width = width;
  to.height = height;
  to.getContext("2d")?.drawImage(from, 0, 0);
}
