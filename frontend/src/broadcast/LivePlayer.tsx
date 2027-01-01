import type { MediaPlayer } from "amazon-ivs-player";
import { PlayerControls } from "./PlayerControls";
import type { ControlOptions } from "./usePlayback";
import { useViewing } from "./useViewing";
import wasmBinary from "amazon-ivs-player/dist/assets/amazon-ivs-wasmworker.min.wasm?url";
import wasmWorker from "amazon-ivs-player/dist/assets/amazon-ivs-wasmworker.min.js?url";
import {
  type ReactNode,
  type Ref,
  useEffect,
  useImperativeHandle,
  useRef,
  useState,
} from "react";
import { Button } from "../ui/parts";
import { PlayIcon, SpeakerIcon, SpeakerMutedIcon } from "../ui/icons";

type State =
  | "loading"
  | "playing"
  /** 쇼호스트의 영상이 오지 않는다. 저절로 다시 틀어 본다. */
  | "waiting"
  /** 브라우저가 누르기 전에는 틀지 않는다. */
  | "blocked"
  | "unsupported";

const MESSAGE: Record<Exclude<State, "playing" | "blocked">, string> = {
  loading: "영상을 불러오는 중",
  waiting: "영상이 끊겼어요. 다시 이어지면 저절로 나와요",
  unsupported:
    "이 브라우저에서는 영상을 볼 수 없어요. 크롬이나 사파리의 새 버전으로 열어 주세요",
};

const RETRY_MS = 5_000;

type Props = {
  controls?: ControlOptions;
  children?: ReactNode;
  /** 시청자로 셀 방송. 없으면 세지 않는다. */
  broadcastId?: number;
  url: string;
  muted: boolean;
  onMute: (muted: boolean) => void;
  /** 끝이 있는 영상(지난 장면)이 끝났을 때. 없으면 끝나도 이어질 때까지 다시 튼다. */
  onEnd?: () => void;
  /** 재생될 때마다 부른다. 버퍼링 뒤에 이어지거나 다시 틀 때도 온다. */
  onPlaying?: () => void;
  /** 누르는 카드의 배경으로 잠깐 튼다. 버튼과 안내 없이, 나오는 동안에만 보인다. */
  preview?: boolean;
  /** 진행 화면에서는 휴대폰 영상 하단을 채팅이 덮는다. */
  overChat?: boolean;
  ref?: Ref<HTMLVideoElement>;
};

/** 방송 중인 영상이나 지난 장면을 튼다. 끊기면 이어질 때까지 다시 틀어 본다. */
export function LivePlayer({
  controls,
  children,
  broadcastId,
  url,
  muted,
  onMute,
  onEnd,
  onPlaying,
  preview,
  overChat,
  ref,
}: Props) {
  const video = useRef<HTMLVideoElement>(null);
  useImperativeHandle(ref, () => video.current!, []);
  const player = useRef<MediaPlayer>(null);
  const [audioHint, showAudioHint] = useState(false);
  useEffect(() => {
    if (!audioHint) return;
    const timer = window.setTimeout(() => showAudioHint(false), 4000);
    return () => clearTimeout(timer);
  }, [audioHint]);
  const [retryCount, reload] = useState(0);
  const [state, setState] = useState<State>("loading");
  useViewing(video, state === "playing" ? broadcastId : undefined);
  // 바뀔 때마다 영상을 처음부터 다시 틀지 않게, 재생기는 지금 값을 여기서 읽는다.
  const latest = useRef({
    muted,
    onMute,
    onEnd,
    onPlaying,
    volume: controls?.volume,
  });
  useEffect(() => {
    latest.current = {
      muted,
      onMute,
      onEnd,
      onPlaying,
      volume: controls?.volume,
    };
  });

  useEffect(() => {
    let left = false;
    let timer: number | undefined;
    let mine: MediaPlayer | undefined;

    const open = async () => {
      // 큰 파일이라 영상을 틀 때 받는다.
      const ivs = await import("./ivsPlayer");
      if (left || !video.current) return;
      if (!ivs.isPlayerSupported) return setState("unsupported");
      const created = ivs.create({
        wasmWorker: new URL(wasmWorker, location.href).href,
        wasmBinary: new URL(wasmBinary, location.href).href,
      });
      mine = created;
      player.current = created;
      created.attachHTMLVideoElement(video.current);
      created.setMuted(latest.current.muted);
      if (latest.current.volume !== undefined && latest.current.volume !== 1)
        created.setVolume(latest.current.volume);

      // 화면을 떠나며 지울 때도 '끝남' 소식이 올 수 있다. 지운 재생기를 다시 부르지 않는다.
      const play = () => {
        if (left) return;
        // 재생기의 Worker는 화면의 주소를 몰라 전체 주소가 필요하다.
        created.load(new URL(url, location.href).href);
        created.play();
      };
      const retry = () => {
        if (left) return;
        setState("waiting");
        clearTimeout(timer);
        timer = window.setTimeout(play, RETRY_MS);
      };
      created.addEventListener(ivs.PlayerState.PLAYING, () => {
        if (left) return;
        clearTimeout(timer);
        setState("playing");
        latest.current.onPlaying?.();
      });
      created.addEventListener(ivs.PlayerState.ENDED, () => {
        if (left) return;
        if (latest.current.onEnd) latest.current.onEnd();
        else retry();
      });
      created.addEventListener(ivs.PlayerEventType.ERROR, (error) => {
        console.warn("영상을 틀지 못함:", error.type, error.code);
        retry();
      });
      // 누르지 않고 들어온 사람에게는 브라우저가 소리를 막는다. 소리 없이라도 먼저 보여 준다.
      created.addEventListener(ivs.PlayerEventType.AUDIO_BLOCKED, () => {
        if (left) return;
        created.setMuted(true);
        created.play();
        latest.current.onMute(true);
        if (!preview && !latest.current.muted) showAudioHint(true);
      });
      created.addEventListener(ivs.PlayerEventType.PLAYBACK_BLOCKED, () => {
        if (!left) setState("blocked");
      });
      play();
    };
    const openOrRetry = () =>
      open().catch((error: Error) => {
        console.error("영상 재생기를 열지 못함:", error.name);
        if (left) return;
        mine?.delete();
        mine = undefined;
        player.current = null;
        setState("waiting");
        timer = window.setTimeout(openOrRetry, RETRY_MS);
      });
    void openOrRetry();

    return () => {
      left = true;
      clearTimeout(timer);
      player.current = null;
      mine?.delete();
    };
  }, [url, retryCount, preview]);

  if (preview) {
    return (
      <video
        ref={video}
        aria-hidden
        tabIndex={-1}
        playsInline
        data-state={state}
        className="absolute inset-0 size-full object-cover sm:max-lg:object-contain opacity-0 transition-opacity duration-300 data-[state=playing]:opacity-100"
      />
    );
  }

  const changeSound = (next: boolean) => {
    showAudioHint(false);
    player.current?.setMuted(next);
    onMute(next);
  };

  return (
    <div
      className={`relative aspect-video ${controls ? "viewer-player" : ""} max-h-(--viewer-height) w-full overflow-hidden ${onEnd ? "[container-type:size]" : ""} ${overChat ? "bg-brand-50 narrow:overflow-visible" : "bg-gray-900"}`}
    >
      <video
        ref={video}
        aria-label="방송 영상"
        data-state={state}
        playsInline
        className="size-full object-contain data-[state=playing]:bg-gray-900"
      />
      {state !== "playing" && (
        <div
          className={`absolute inset-0 flex items-center justify-center ${overChat ? "bg-brand-50 text-brand-600" : "bg-gray-900 text-white"} ${onEnd ? "viewer-replay-message" : ""}`}
        >
          {state === "blocked" ? (
            <Button
              tone="overlay"
              className={`gap-2 ${overChat ? "narrow:absolute narrow:top-2 narrow:z-20" : ""}`}
              onClick={() => player.current?.play()}
            >
              <PlayIcon className="size-5" />
              영상 보기
            </Button>
          ) : (
            // 기업이 눕힌 휴대폰으로 확인할 때도 영상 폭보다 넓은 카메라 칸의 위 40%가 비어 있다.
            <p
              role="status"
              className={`flex items-center gap-2 px-3 text-center text-body-14 font-semibold break-keep lg:gap-3 lg:text-title-16 ${overChat ? "narrow:absolute narrow:top-[min(0.5rem,3%)] narrow:left-1/2 narrow:w-screen narrow:-translate-x-1/2 narrow:justify-center narrow:pr-22" : ""}`}
            >
              {state !== "unsupported" && (
                <span className="size-5 shrink-0 rounded-full border-2 border-current/30 border-t-current motion-safe:animate-spin" />
              )}
              <span className="text-balance">{MESSAGE[state]}</span>
            </p>
          )}
        </div>
      )}
      {controls && muted && audioHint && state === "playing" && (
        <button
          type="button"
          className="audio-hint absolute top-1/2 left-1/2 z-[6] flex min-h-11 -translate-x-1/2 -translate-y-1/2 items-center gap-2 rounded-full bg-video/85 px-4 text-body-14 font-bold whitespace-nowrap text-white"
          onClick={() => changeSound(false)}
        >
          <SpeakerIcon className="size-5" />
          탭하여 소리 켜기
        </button>
      )}
      {controls && (
        <PlayerControls
          layout={controls}
          player={player}
          video={video}
          replay={!!onEnd}
          state={state}
          muted={muted}
          onMute={changeSound}
          reload={() => {
            setState("loading");
            reload((count) => count + 1);
          }}
        />
      )}
      {/* 재생을 준비하는 동안에도 3D 캔버스는 실제 크기로 그릴 수 있어야 한다. */}
      {children && state !== "unsupported" && (
        <div
          className={state === "playing" ? "contents" : "invisible"}
          inert={state !== "playing"}
        >
          {children}
        </div>
      )}
      {!controls && state === "playing" && (
        <Button
          tone="overlay"
          title={muted ? "소리 켜기" : "소리 끄기"}
          className={
            overChat
              ? "absolute top-2 left-2 z-20"
              : "viewer-audio absolute bottom-2 left-2 size-11 rounded-full! border-0! bg-video/75! p-0! text-white! hover:bg-video/95! focus-visible:outline-white! lg:bottom-4 lg:left-4"
          }
          onClick={() => changeSound(!muted)}
        >
          {!overChat &&
            (muted ? (
              <SpeakerMutedIcon className="size-6" />
            ) : (
              <SpeakerIcon className="size-6" />
            ))}
          <span className={overChat ? undefined : "sr-only"}>
            {muted ? "소리 켜기" : "소리 끄기"}
          </span>
        </Button>
      )}
    </div>
  );
}
