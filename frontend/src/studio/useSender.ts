import {
  useCallback,
  useEffect,
  useEffectEvent,
  useRef,
  useState,
} from "react";
import type { AmazonIVSBroadcastClient } from "amazon-ivs-web-broadcast";
import { ApiError } from "../api/client";
import { openIngest } from "../api/broadcasts";
import { type SendVideo, videoSwitcher } from "./cameraInput";

export type Sending =
  | { state: "off" }
  /** 처음 잇거나, 끊겨서 다시 잇는 중. */
  | { state: "connecting" }
  /** soundBlocked이면 브라우저가 누르기 전에는 소리를 내보내지 않는 것이다. */
  | { state: "on"; soundBlocked: boolean; sendVideo: SendVideo }
  | { state: "failed"; message: string }
  /** 영상을 보내지 않는 서버. */
  | { state: "none" };

const RETRY_MS = 3_000;
/**
 * 테스트하는 동안은 보는 요금이 절반인 480p로 보낸다. MVP나 배포 단계에서 1280x720, 2500으로 올린다(adr.md #251).
 *
 * BASIC 채널은 480p까지는 1500kbps, 그보다 크면 3500kbps까지만 받고 넘으면 끊길 수 있다. 여기에 소리가 더해지고, 화질을
 * 여러 개로 나눠 주지 않아 휴대폰 데이터로 보는 사람도 끊기지 않아야 하므로 한도보다 낮춘다. maxBitrate는 IVS에 알려 주는
 * 값이고, 브라우저는 IVS가 답으로 돌려준 제한을 지킨다.
 */
const QUALITY = {
  maxResolution: { width: 852, height: 480 },
  maxFramerate: 30,
  maxBitrate: 1200,
};
const CANNOT_SEND = "영상을 보내지 못했어요. 인터넷 연결을 확인해 주세요.";
const NOT_SUPPORTED =
  "이 브라우저에서는 영상을 보낼 수 없어요. 크롬이나 사파리의 새 버전으로 열어 주세요.";

type SenderOptions = {
  id: number;
  stream: MediaStream | null;
  wanted: boolean;
  live: boolean;
  changingCamera: boolean;
  attempt?: number;
  silent: boolean;
  onVideo: (joined: boolean) => void;
  onStartError: (message: string) => void;
};

/**
 * 카메라 영상을 시청자에게 보낸다. wanted가 참이고 영상이 있는 동안 보내고, 화면을 떠나면 멈춘다.
 *
 * silent이면 시청자에게 나가는 소리만 끈다. 마이크는 끄지 않는다. 같은 마이크로 바로잡는 말을 듣는다.
 *
 * 방송 중(live)에는 끊겨도 다시 잇는다. 켜기 전에 실패하면 멈추고 알린다. 끊기면 onVideo(false)를, 이어지면
 * onVideo(true)를 부른다. 이어지는 순간의 silent를 부르는 쪽이 새로 정하게 한다.
 */
export function useSender({
  id,
  stream,
  wanted,
  live,
  changingCamera,
  attempt = 0,
  silent,
  onVideo,
  onStartError,
}: SenderOptions): [Sending, () => void] {
  const [sending, setSending] = useState<Sending>({ state: "off" });
  const audio = useRef<AudioContext>(null);
  const isLive = useEffectEvent(() => live);
  const switching = useEffectEvent(() => changingCamera);
  const failed = useEffectEvent((message: string) => {
    if (live) setSending({ state: "failed", message });
    else onStartError(message);
  });
  const tellVideo = useEffectEvent(onVideo);
  const sender = useRef<AmazonIVSBroadcastClient>(null);
  const isSilent = useRef(silent);
  useEffect(() => {
    isSilent.current = silent;
    if (silent) sender.current?.disableAudio();
    else sender.current?.enableAudio();
  }, [silent]);

  useEffect(() => {
    if (!wanted || !stream) return;
    let left = false;
    let timer: number | undefined;
    let client: AmazonIVSBroadcastClient | undefined;

    const close = () => {
      tellVideo(false);
      audio.current = null;
      sender.current = null;
      const old = client;
      // 지울 때도 '끊김' 소식이 오므로 먼저 비워 다시 잇지 않게 한다.
      client = undefined;
      old?.delete();
    };
    const fail = (message: string) => {
      close();
      if (left) return;
      if (isLive()) {
        setSending({ state: "connecting" });
        clearTimeout(timer);
        timer = window.setTimeout(open, RETRY_MS);
        return;
      }
      failed(message);
    };
    // 저절로는 다시 하지 않는다. 다시 로그인하고 누를 수는 있다.
    const stop = (message: string) => {
      close();
      if (!left) failed(message);
    };

    const open = async () => {
      // 한 대만 열리는 휴대폰은 전환 중에 기존 영상이 이미 꺼져 있을 수 있다.
      if (switching()) {
        timer = window.setTimeout(open, RETRY_MS);
        return;
      }
      setSending({ state: "connecting" });
      try {
        const ingest = await openIngest(id);
        if (left) return;
        if (!ingest) return setSending({ state: "none" });
        // 방송하는 사람만 쓰는 큰 파일이라 이때 받는다.
        const ivs = await import("amazon-ivs-web-broadcast");
        if (left) return;
        if (!ivs.isSupported()) return stop(NOT_SUPPORTED);

        const mine = ivs.create({
          streamConfig: QUALITY,
          ingestEndpoint: ingest.endpoint,
          networkReconnectConfig: { reconnect: true, timeout: 10_000 },
        });
        client = mine;
        const lost = () => {
          if (client === mine) fail(CANNOT_SEND);
        };
        mine.on(ivs.BroadcastClientEvents.ERROR, lost);
        mine.on(
          ivs.BroadcastClientEvents.CONNECTION_STATE_CHANGE,
          (state?: string) => {
            if (client !== mine) return;
            if (state === "failed" || state === "closed") lost();
            else if (state === "disconnected") {
              tellVideo(false);
              setSending({ state: "connecting" });
            } else if (state === "connected") {
              tellVideo(true);
              showOn();
            }
          },
        );
        const context = mine.getAudioContext();
        audio.current = context;
        const sendVideo = videoSwitcher(mine, () => client === mine);
        const showOn = () =>
          setSending({
            state: "on",
            soundBlocked: context.state !== "running",
            sendVideo,
          });
        context.onstatechange = () => {
          if (client === mine && mine.getConnectionState() === "connected") {
            showOn();
          }
        };
        await sendVideo(stream.getVideoTracks()[0]);
        if (client !== mine) return;
        await mine.addAudioInputDevice(
          new MediaStream(stream.getAudioTracks()),
          "mic",
        );
        if (client !== mine) return;
        // 넣은 소리마다 끄는 것이라, 새로 이을 때마다 소리를 넣은 뒤 내보내기 전에 끈다.
        if (isSilent.current) mine.disableAudio();
        sender.current = mine;
        void context.resume();
        await mine.startBroadcast(ingest.streamKey);
      } catch (error) {
        if (left) return;
        if (error instanceof ApiError) {
          // 끝난 방송, 풀린 로그인은 다시 해도 같다.
          const final = ["INVALID_STATE", "NOT_FOUND", "UNAUTHORIZED"];
          if (final.includes(error.code)) return stop(error.message);
          return fail(error.message);
        }
        console.error("영상을 보내지 못함:", (error as Error).name);
        fail(CANNOT_SEND);
      }
    };
    void open();

    return () => {
      left = true;
      clearTimeout(timer);
      close();
      setSending({ state: "off" });
    };
  }, [id, stream, wanted, attempt]);

  const unblockSound = useCallback(() => void audio.current?.resume(), []);
  return [sending, unblockSound];
}
