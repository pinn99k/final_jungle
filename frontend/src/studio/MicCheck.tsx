import { useEffect, useRef, useState } from "react";
import { Button } from "../ui/parts";

/** 막대의 왼쪽 끝과 오른쪽 끝. 0dB가 마이크가 담을 수 있는 가장 큰 소리다. */
const QUIET_DB = -60;
const LOUD_DB = -10;
/** 이보다 크면 말소리로 본다. 조용한 방의 소음은 보통 이보다 작다. */
const VOICE_DB = -45;
const SILENT_MS = 5_000;
const TICK_MS = 100;

type Heard = "waiting" | "heard" | "silent" | "blocked";

const GUIDE: Record<Heard, string> = {
  waiting: "말해 보세요. 막대가 움직이면 돼요.",
  heard: "소리가 잘 들어와요.",
  silent: "소리가 안 들려요. 음소거인지 확인해 주세요.",
  blocked: "브라우저가 소리 확인을 막고 있어요.",
};

type Props = {
  stream: MediaStream;
  /** 고른 마이크가 열리지 않아 기본 마이크로 열었다. */
  otherMic: boolean;
  onPick: (micId: string) => void;
};

/** 방송을 켜기 전에 말해 보고, 마이크로 소리가 들어오는지 눈으로 보는 자리. 소리를 저장하거나 보내지 않는다. */
export function MicCheck({ stream, otherMic, onPick }: Props) {
  const bar = useRef<HTMLDivElement>(null);
  const [heard, setHeard] = useState<Heard>("waiting");
  const context = useRef<AudioContext>(null);
  const mics = useMics(stream);

  useEffect(() => {
    const audio = new AudioContext();
    context.current = audio;
    const analyser = audio.createAnalyser();
    audio.createMediaStreamSource(stream).connect(analyser);
    const samples = new Float32Array(analyser.fftSize);
    let silentFor = 0;

    const timer = window.setInterval(() => {
      if (audio.state !== "running") return setHeard("blocked");
      analyser.getFloatTimeDomainData(samples);
      const power =
        samples.reduce((sum, value) => sum + value * value, 0) / samples.length;
      const db = 10 * Math.log10(power || Number.MIN_VALUE);
      const level = (db - QUIET_DB) / (LOUD_DB - QUIET_DB);
      // 1초에 열 번 바뀌므로 화면을 다시 그리지 않고 막대만 움직인다.
      if (bar.current) {
        bar.current.style.transform = `scaleX(${Math.min(Math.max(level, 0), 1)})`;
      }
      silentFor += TICK_MS;
      // 한 번 들렸으면 말을 멈춰도 괜찮다고 둔다.
      setHeard((before) =>
        db > VOICE_DB || before === "heard"
          ? "heard"
          : silentFor >= SILENT_MS
            ? "silent"
            : "waiting",
      );
    }, TICK_MS);
    return () => {
      clearInterval(timer);
      void audio.close();
    };
  }, [stream]);

  return (
    <section
      aria-label="마이크 확인"
      className="grid w-full min-w-0 grid-cols-1 items-center gap-1 lg:grid-cols-[minmax(0,1fr)_minmax(0,40%)] lg:gap-x-6 lg:gap-y-2"
    >
      <div className="flex min-w-0 items-center gap-3">
        <b className="shrink-0 text-body-14">마이크</b>
        <div
          aria-hidden="true"
          className="h-2 min-w-20 flex-1 overflow-hidden rounded-full bg-gray-200"
        >
          <div
            ref={bar}
            className="size-full origin-left bg-brand-600 [transform:scaleX(0)] motion-safe:transition-transform motion-safe:duration-100"
          />
        </div>
      </div>
      {/* 정해진 칸을 넘치지 않게, 소리 확인이 막히면 고르는 칸의 자리에 푸는 버튼을 둔다. */}
      {heard === "blocked" && (
        <Button
          className="lg:col-start-2 lg:row-span-2"
          tone="plain"
          onClick={() => void context.current?.resume()}
        >
          소리 확인하기
        </Button>
      )}
      {heard !== "blocked" && mics.length > 1 && (
        <select
          aria-label="쓸 마이크"
          className="min-h-11 w-full min-w-0 rounded-lg border border-gray-300 bg-white px-3 text-base focus:border-gray-900 focus:outline-2 focus:-outline-offset-2 focus:outline-gray-900 lg:col-start-2 lg:row-span-2"
          value={stream.getAudioTracks()[0].getSettings().deviceId}
          onChange={({ target }) => onPick(target.value)}
        >
          {mics.map(({ deviceId, label }) => (
            <option key={deviceId} value={deviceId}>
              {label}
            </option>
          ))}
        </select>
      )}
      <p
        role="status"
        className={`text-body-14 font-medium lg:col-start-1 ${heard === "silent" ? "text-warning" : heard === "heard" ? "text-leaf" : "text-gray-500"}`}
      >
        {otherMic && heard === "heard"
          ? "고른 마이크를 켜지 못해 기본 마이크로 바꿨어요."
          : GUIDE[heard]}
      </p>
    </section>
  );
}

/** 고를 수 있는 마이크. 꽂거나 빼면 다시 읽는다. */
function useMics(stream: MediaStream) {
  const [mics, setMics] = useState<MediaDeviceInfo[]>([]);

  useEffect(() => {
    let left = false;
    const read = async () => {
      const devices = await navigator.mediaDevices.enumerateDevices();
      if (left) return;
      setMics(
        devices.filter(
          // 크롬은 통화용으로 고른 마이크를 'communications'로 한 번 더 준다.
          ({ kind, deviceId }) =>
            kind === "audioinput" && deviceId !== "communications",
        ),
      );
    };
    const reread = () =>
      void read().catch((error: Error) =>
        console.error("마이크 목록을 읽지 못함:", error.name),
      );
    reread();
    navigator.mediaDevices.addEventListener("devicechange", reread);
    return () => {
      left = true;
      navigator.mediaDevices.removeEventListener("devicechange", reread);
    };
  }, [stream]);

  return mics;
}
