import { useEffect, useEffectEvent, useRef, useState } from "react";
import { type DemoChannel, introducing, onAirAt } from "./demoChannels";
import { demoDuration, demoVideo } from "./demoTimeline";

type Status =
  "loading" | "delayed" | "playing" | "paused" | "blocked" | "failed";

/** 잠깐 멈췄다가 돌아와도 현재 방송에 합류한다. */
export function useDemoPlayer(channel: DemoChannel) {
  const video = useRef<HTMLVideoElement>(null);
  const backdrop = useRef<HTMLCanvasElement>(null);
  const held = useRef(false);
  const file = channel.own?.src ?? demoVideo;
  const length = channel.own?.duration ?? demoDuration;
  const [source, setSource] = useState(file);
  const [status, setStatus] = useState<Status>("loading");
  const [muted, setMuted] = useState(true);
  const [seconds, setSeconds] = useState(0);
  const [offer, setOffer] = useState(() => introducing(channel, 0));

  function sync(el: HTMLVideoElement, join = false) {
    const { time, elapsed, from, to } = onAirAt(channel, Date.now());
    const position = el.currentTime;
    if (
      join ||
      position < from ||
      position >= to ||
      Math.abs(position - time) > 1.5
    ) {
      el.currentTime = time;
    }
    setSeconds(Math.floor(elapsed));
    setOffer(introducing(channel, el.currentTime));
  }

  function joinNow(el: HTMLVideoElement) {
    if (document.hidden) return;
    held.current = false;
    // 데이터 절약 설정으로 미리 읽기가 막혔으면 사용자의 재생 요청으로 먼저 영상을 연다.
    if (el.readyState >= HTMLMediaElement.HAVE_METADATA) {
      if (
        !Number.isFinite(el.duration) ||
        Math.abs(el.duration - length) >= 1
      ) {
        setStatus("failed");
        return;
      }
      sync(el, true);
    }
    setStatus("loading");
    void el.play().catch((error) => {
      if (video.current !== el || document.hidden || held.current || !el.paused)
        return;
      setStatus(error.name === "NotSupportedError" ? "failed" : "blocked");
    });
  }

  const resume = useEffectEvent(joinNow);
  const failed = status === "failed";
  useEffect(() => {
    const el = video.current;
    if (!el) return;
    el.src = source;
    function visibility() {
      if (!el || held.current) return;
      if (document.hidden) el.pause();
      else resume(el);
    }
    document.addEventListener("visibilitychange", visibility);
    return () => {
      document.removeEventListener("visibilitychange", visibility);
      // 노드가 사라져도 남을 수 있는 범위 요청과 디코더를 함께 해제한다.
      el.pause();
      el.removeAttribute("src");
      el.load();
    };
  }, [failed, source]);

  // 서버가 응답을 끝내지 않거나 중간에 버퍼가 떨어지면 error 이벤트가 오지 않을 수 있다.
  const watching =
    status === "loading" || status === "delayed" || status === "playing";
  useEffect(() => {
    const el = video.current;
    if (!el || !watching) return;
    let previous = el.currentTime;
    let waiting = 0;
    const timer = window.setInterval(() => {
      const moved =
        !el.paused &&
        !el.seeking &&
        el.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA &&
        el.currentTime !== previous;
      previous = el.currentTime;
      if (document.hidden || held.current || moved) {
        waiting = 0;
        if (moved) setStatus("playing");
      } else if (++waiting >= 12) setStatus("failed");
      else if (waiting >= 2) setStatus("delayed");
    }, 1000);
    return () => clearInterval(timer);
  }, [watching]);

  return {
    status,
    seconds,
    offer,
    muted,
    backdrop,
    toggleSound() {
      if (video.current) {
        video.current.muted = !video.current.muted;
        setMuted(video.current.muted);
      }
    },
    togglePlay() {
      const el = video.current;
      if (!el) return;
      if (el.paused || status !== "playing") joinNow(el);
      else {
        held.current = true;
        el.pause();
        setStatus("paused");
      }
    },
    retry() {
      held.current = false;
      setSource(`${file}?retry=${Date.now()}`);
      setMuted(true);
      setStatus("loading");
    },
    media: {
      ref: video,
      muted,
      onLoadedMetadata() {
        if (video.current && !held.current) joinNow(video.current);
      },
      onPlaying() {
        if (video.current && !video.current.paused) setStatus("playing");
      },
      onPause() {
        if (!document.hidden && video.current?.paused && status === "playing")
          setStatus("paused");
      },
      onTimeUpdate() {
        const el = video.current;
        if (
          !el ||
          el.seeking ||
          el.paused ||
          el.readyState < HTMLMediaElement.HAVE_CURRENT_DATA
        )
          return;
        sync(el);
        // 두 번째 영상을 내려받지 않고 같은 프레임을 작게 복사해 가로 화면의 빈 곳만 채운다.
        const canvas = backdrop.current;
        if (canvas?.offsetWidth)
          canvas
            .getContext("2d")
            ?.drawImage(el, 0, 0, canvas.width, canvas.height);
      },
      onEnded() {
        if (video.current && !held.current) joinNow(video.current);
      },
      onError() {
        setStatus("failed");
      },
    },
  };
}
