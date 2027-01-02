import type { MediaPlayer } from "amazon-ivs-player";
import wasmBinary from "amazon-ivs-player/dist/assets/amazon-ivs-wasmworker.min.wasm?url";
import wasmWorker from "amazon-ivs-player/dist/assets/amazon-ivs-wasmworker.min.js?url";
import { useEffect, useRef, useState } from "react";
import {
  PauseIcon,
  PlayIcon,
  SpeakerIcon,
  SpeakerMutedIcon,
} from "../ui/icons";
import { Button } from "../ui/parts";

type State =
  | "loading"
  | "playing"
  | "paused"
  | "blocked"
  | "failed"
  | "ended"
  | "unsupported";
type Props = { url: string; positionMs: number; onRetry: () => void };

// 시청자 신호와 상품 반응을 남기지 않고, 고른 위치로 이동하기 전의 영상은 가린다.
export function ReportVideo({ url, positionMs, onRetry }: Props) {
  const video = useRef<HTMLVideoElement>(null);
  const player = useRef<MediaPlayer | null>(null);
  const [state, setState] = useState<State>("loading");
  const [muted, setMuted] = useState(true);
  useEffect(() => {
    let closed = false;
    let timer: number;
    const dispose = () => {
      closed = true;
      clearTimeout(timer);
      player.current?.delete();
      player.current = null;
    };
    function fail() {
      if (closed) return;
      dispose();
      setState("failed");
    }
    async function start() {
      const ivs = await import("../broadcast/ivsPlayer");
      if (closed || !video.current) return;
      if (!ivs.isPlayerSupported) {
        clearTimeout(timer);
        setState("unsupported");
        return;
      }
      const p = ivs.create({
        wasmWorker: new URL(wasmWorker, location.href).href,
        wasmBinary: new URL(wasmBinary, location.href).href,
      });
      player.current = p;
      p.attachHTMLVideoElement(video.current);
      p.setMuted(true);
      let positioned = positionMs === 0;
      let playing = false;
      function reveal() {
        if (!closed && playing && positioned) {
          clearTimeout(timer);
          setState("playing");
        }
      }
      p.addEventListener(ivs.PlayerEventType.ERROR, fail);
      p.addEventListener(ivs.PlayerState.READY, () => {
        if (closed) return;
        if (!positioned) p.seekTo(positionMs / 1000);
        p.play();
      });
      p.addEventListener(ivs.PlayerEventType.SEEK_COMPLETED, (seconds) => {
        if (Math.round(seconds * 1000) !== positionMs) return;
        positioned = true;
        reveal();
      });
      p.addEventListener(ivs.PlayerState.PLAYING, () => {
        playing = true;
        reveal();
      });
      p.addEventListener(ivs.PlayerEventType.PLAYBACK_BLOCKED, () => {
        if (closed) return;
        clearTimeout(timer);
        setState("blocked");
      });
      p.addEventListener(ivs.PlayerState.ENDED, () => {
        if (closed) return;
        dispose();
        setState("ended");
      });
      p.load(new URL(url, location.href).href);
    }
    timer = window.setTimeout(fail, 10000);
    void start().catch(fail);
    return dispose;
  }, [url, positionMs]);

  if (state === "unsupported")
    return <p role="status">이 브라우저에서는 다시보기를 재생할 수 없어요.</p>;
  if (state === "failed" || state === "ended") {
    return (
      <div className="grid justify-items-start gap-4">
        <p role="status">
          {state === "ended"
            ? "다시보기가 끝났어요."
            : "이 장면을 재생하지 못했어요."}
        </p>
        <Button tone="plain" onClick={onRetry}>
          {state === "ended" ? "이 장면 다시 보기" : "다시 시도"}
        </Button>
      </div>
    );
  }
  const visible = state === "playing" || state === "paused";
  return (
    <>
      <div className="relative aspect-video overflow-hidden rounded-xl bg-gray-900">
        <video
          aria-label="선택한 시각의 방송 영상"
          ref={video}
          playsInline
          className={`size-full object-contain ${visible ? "" : "opacity-0"}`}
        />
        {!visible && (
          <div className="absolute inset-0 grid place-items-center">
            {state === "blocked" ? (
              <Button tone="overlay" onClick={() => player.current?.play()}>
                영상 재생
              </Button>
            ) : (
              <p role="status" className="text-body-14 text-white">
                장면을 불러오고 있어요.
              </p>
            )}
          </div>
        )}
      </div>
      <div className="mt-3 flex min-h-11 flex-wrap justify-center gap-2">
        {visible && (
          <>
            <Button
              tone="plain"
              className="gap-2 px-3!"
              onClick={() => {
                if (state === "playing") {
                  player.current?.pause();
                  setState("paused");
                } else player.current?.play();
              }}
            >
              {state === "playing" ? (
                <>
                  <PauseIcon className="size-4" />
                  일시정지
                </>
              ) : (
                <>
                  <PlayIcon className="size-4" />
                  재생
                </>
              )}
            </Button>
            <Button
              tone="plain"
              className="gap-2 px-3!"
              onClick={() => {
                player.current?.setMuted(!muted);
                setMuted(!muted);
              }}
            >
              {muted ? (
                <>
                  <SpeakerMutedIcon className="size-4" />
                  소리 켜기
                </>
              ) : (
                <>
                  <SpeakerIcon className="size-4" />
                  소리 끄기
                </>
              )}
            </Button>
          </>
        )}
      </div>
    </>
  );
}
