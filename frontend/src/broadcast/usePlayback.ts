import type { ExpandProduct } from "./useFullscreen";
import type { ReplayGuide } from "./ReplaySeek";
import type { MediaPlayer } from "amazon-ivs-player";
import {
  type PointerEvent,
  type RefObject,
  useEffect,
  useEffectEvent,
  useRef,
  useState,
} from "react";
export type ViewerTab = "chat" | "test" | "products" | "timeline";
export type PlayerLayout = {
  id: number;
  full: boolean;
  wide: boolean;
  canWiden: boolean;
  toggleFull: () => void;
  expandProduct?: ExpandProduct;
  toggleWide: () => void;
  panel?: ViewerTab;
  selectPanel: (tab?: ViewerTab) => void;
  hasTimeline: boolean;
  isLive: boolean;
  guide?: ReplayGuide;
};
export type ControlOptions = PlayerLayout & {
  volume: number;
  setVolume: (volume: number) => void;
};
export type PlayerProps = {
  layout: ControlOptions;
  video: RefObject<HTMLVideoElement | null>;
  player: RefObject<MediaPlayer | null>;
  replay: boolean;
  state: "playing" | "loading" | "blocked" | "unsupported" | "waiting";
  muted: boolean;
  onMute: (next: boolean) => void;
  reload: () => void;
};
export function usePlayback({
  layout,
  video,
  player,
  replay,
  state,
  muted,
  onMute,
  reload,
}: PlayerProps) {
  const {
    full,
    wide,
    panel,

    volume,
    setVolume,
    toggleFull,
    toggleWide,
  } = layout;
  const ready = state === "playing";
  const remember = useEffectEvent((seconds: number) =>
    layout.guide?.remember(seconds),
  );
  const resume = useRef(layout.guide?.initial);
  const [paused, setPaused] = useState(false);
  const [time, setTime] = useState({ position: 0, duration: 0 });
  const pip =
    !!document.pictureInPictureEnabled &&
    typeof HTMLVideoElement.prototype.requestPictureInPicture === "function";
  const [canAdjust] = useState(() => {
    // 일부 휴대폰에서는 기기 버튼으로만 소리를 바꿀 수 있다.
    const test = document.createElement("video");
    test.volume = 0.5;
    return test.volume === 0.5;
  });
  const [small, setSmall] = useState(false);
  const [sleep, setSleep] = useState(false);
  const [lock, setLock] = useState(false);
  if (!full && lock) setLock(false);
  const locked = full && lock;

  const [feedback, inform] = useState("");
  const hide = useRef<number>(undefined);
  const hint = useRef<number>(undefined);
  const click = useRef<number>(undefined);
  const tap = useRef<{ at: number; side: number }>(undefined);
  function wake() {
    setSleep(false);
    clearTimeout(hide.current);
    hide.current = window.setTimeout(() => setSleep(true), 3000);
  }
  useEffect(() => () => clearTimeout(hint.current), []);
  function note(text: string) {
    inform(text);
    clearTimeout(hint.current);
    hint.current = window.setTimeout(() => inform(""), 1800);
  }
  useEffect(() => {
    const frame = requestAnimationFrame(wake);
    return () => {
      cancelAnimationFrame(frame);
      clearTimeout(hide.current);
    };
  }, [full, ready, paused, locked, panel]);
  useEffect(() => {
    const element = video.current;
    if (!element) return;
    const changed = () =>
      setSmall(document.pictureInPictureElement === element);

    const sync = () => {
      const p = player.current;
      if (!p || !ready) return;
      setPaused(p.isPaused());
      if (!replay) return;
      const duration = p.getDuration();
      let position = p.getPosition();
      if (
        resume.current !== undefined &&
        Number.isFinite(duration) &&
        duration > 0
      ) {
        position = Math.min(resume.current, duration);
        resume.current = undefined;
        p.seekTo(position);
      }
      if (Number.isFinite(position)) remember(position);
      if (
        Number.isFinite(duration) &&
        duration > 0 &&
        Number.isFinite(position)
      )
        setTime({
          position: Math.min(duration, Math.max(0, position)),
          duration,
        });
    };
    const events = [
      "play",
      "pause",
      "playing",
      "seeked",
      "durationchange",
      ...(replay ? ["timeupdate"] : []),
    ];
    for (const event of events) element.addEventListener(event, sync);
    element.addEventListener("enterpictureinpicture", changed);
    element.addEventListener("leavepictureinpicture", changed);
    const frame = requestAnimationFrame(sync);
    return () => {
      cancelAnimationFrame(frame);
      for (const event of events) element.removeEventListener(event, sync);
      element.removeEventListener("enterpictureinpicture", changed);
      element.removeEventListener("leavepictureinpicture", changed);

      clearTimeout(click.current);
      click.current = undefined;
    };
  }, [ready, player, replay, video]);
  function play() {
    const p = player.current;
    if (!ready || !p) return;
    if (paused) {
      // 라이브는 버퍼에 남아 있던 과거 화면으로 상품을 오인하지 않게 새로 연결한다.
      if (replay) p.play();
      else reload();
    } else p.pause();
    setPaused(!paused);
    wake();
  }
  function seek(value: number) {
    if (!ready || !replay || !time.duration) return;
    const position = Math.min(time.duration, Math.max(0, value));
    player.current?.seekTo(position);
    layout.guide?.remember(position);
    setTime({ ...time, position });
    wake();
  }
  function skip(amount: number) {
    if (!time.duration) return;
    seek(time.position + amount);
    note(amount > 0 ? "10초 앞으로" : "10초 뒤로");
  }
  function adjust(value: number) {
    const next = Math.round(Math.min(1, Math.max(0, value)) * 100) / 100;
    if (next > 0) {
      player.current?.setVolume(next);
      setVolume(next);
    }
    onMute(!next);
    wake();
  }
  async function picture() {
    try {
      if (document.pictureInPictureElement === video.current)
        await document.exitPictureInPicture();
      else await video.current?.requestPictureInPicture();
    } catch {
      note("이 기기에서는 작은 창을 열 수 없어요.");
    }
  }
  // 채팅을 쓰거나 상품을 고르는 중에는 재생 단축키로 입력을 가로채지 않는다.
  const key = useEffectEvent((e: KeyboardEvent) => {
    if (
      e.defaultPrevented ||
      e.isComposing ||
      e.ctrlKey ||
      e.metaKey ||
      e.altKey ||
      locked ||
      document.querySelector("dialog[open]")
    )
      return;
    const target = e.target;
    if (
      target instanceof Element &&
      (target.closest(
        "input,textarea,select,[contenteditable],[role=tablist]",
      ) ||
        (e.code === "Space" && target.closest("button,a,summary")))
    )
      return;
    if (e.code === "KeyF" && !e.repeat) toggleFull();
    else if (e.code === "KeyT" && layout.canWiden && !full && !e.repeat)
      toggleWide();
    else if (e.key === "Escape" && wide) toggleWide();
    else if (e.code === "KeyM" && ready && !e.repeat) onMute(!muted);
    else if ((e.code === "Space" || e.code === "KeyK") && ready && !e.repeat)
      play();
    else if ((e.code === "ArrowLeft" || e.code === "KeyJ") && replay) skip(-10);
    else if ((e.code === "ArrowRight" || e.code === "KeyL") && replay) skip(10);
    else if (e.code === "ArrowUp" && ready && canAdjust)
      adjust((muted ? 0 : volume) + 0.05);
    else if (e.code === "ArrowDown" && ready && canAdjust)
      adjust((muted ? 0 : volume) - 0.05);
    else return;
    e.preventDefault();
    wake();
  });
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => key(e);
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
  const hidden = sleep && ready && !paused && !locked;
  function onSurface(e: PointerEvent<HTMLDivElement>) {
    if (!e.isPrimary || e.button !== 0) return;
    if (e.pointerType === "mouse") {
      if (click.current !== undefined) {
        clearTimeout(click.current);
        click.current = undefined;
        toggleFull();
      } else
        click.current = window.setTimeout(() => {
          click.current = undefined;
          play();
        }, 270);
      return;
    }
    const rect = e.currentTarget.getBoundingClientRect();
    const part = (e.clientX - rect.left) / rect.width;
    const side = part < 0.35 ? -1 : part > 0.65 ? 1 : 0;
    const at = performance.now();
    if (tap.current?.side === side && at - tap.current.at < 340) {
      if (replay && side) skip(side * 10);
      else toggleFull();
      tap.current = undefined;
      wake();
    } else {
      tap.current = { at, side };
      if (hidden) wake();
      else setSleep(true);
    }
  }
  return {
    ready,
    paused,
    time,
    pip,
    small,
    canAdjust,
    hidden,
    locked,
    setLock,
    feedback,
    wake,
    play,
    seek,
    skip,
    adjust,
    picture,
    onSurface,
  };
}
