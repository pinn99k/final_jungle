import { useCallback, useEffect, useState } from "react";
import { type Lens, type SendVideo, switchLens, VIDEO } from "./cameraInput";

export type Camera =
  | { state: "asking" }
  | {
      state: "on";
      stream: MediaStream;
      video: MediaStreamTrack;
      changing?: "camera" | "mic";
      message?: string;
      notify: (message?: string) => void;
      flip: (target: Lens, send?: SendVideo) => void;
      pickMic: (micId: string) => void;
      /** 거짓이면 기기에서 마이크를 꺼 둔 것이다. */
      micOn: boolean;
      /** 고른 마이크가 열리지 않아 기본 마이크로 열었다. */
      otherMic: boolean;
    }
  /** help는 고치는 방법. */
  | { state: "off"; help: string };

const HELP: Record<string, string> = {
  NotAllowedError:
    "카메라와 마이크를 쓸 수 없어요. 주소창 옆의 설정에서 둘 다 허용한 뒤 다시 확인해 주세요.",
  NotFoundError:
    "카메라나 마이크를 찾지 못했어요. 연결한 뒤 다시 확인해 주세요.",
  NotReadableError:
    "다른 프로그램이 카메라나 마이크를 쓰고 있어요. 그 프로그램을 끈 뒤 다시 확인해 주세요.",
  NotSupportedError:
    "카메라를 지원하는 브라우저에서 열어 주세요. 크롬이나 사파리를 써 보세요.",
  SecurityError:
    "카메라와 마이크를 쓰려면 https로 시작하는 주소에서 열어 주세요.",
};
const UNKNOWN =
  "카메라와 마이크를 켜지 못했어요. 연결을 확인한 뒤 다시 확인해 주세요.";
const LOST = "카메라나 마이크가 끊겼어요. 다시 연결한 뒤 다시 확인해 주세요.";

/** 고른 마이크. 방송 중에 새로 고쳐도 다른 마이크로 바뀌지 않게 이 브라우저에 남긴다. */
const MIC_KEY = "micId";

function storedMic() {
  try {
    return localStorage.getItem(MIC_KEY);
  } catch {
    // 저장소를 차단한 브라우저에서도 기본 마이크로 방송할 수 있다.
    return null;
  }
}

/** 카메라와 마이크를 허용한 뒤에만 목록을 읽는다. */
export function useDevices(stream: MediaStream | null) {
  const [devices, setDevices] = useState<MediaDeviceInfo[]>([]);
  useEffect(() => {
    if (!stream) return;
    let version = 0;
    const read = async () => {
      const requested = ++version;
      try {
        const list = await navigator.mediaDevices.enumerateDevices();
        if (requested === version) setDevices(list);
      } catch (error) {
        console.warn(
          "카메라와 마이크 목록을 읽지 못함:",
          (error as Error).name,
        );
        if (requested === version) setDevices([]);
      }
    };
    void read();
    navigator.mediaDevices.addEventListener("devicechange", read);
    return () => {
      version++;
      navigator.mediaDevices.removeEventListener("devicechange", read);
    };
  }, [stream]);
  return devices;
}

/** 화면을 여는 동안 카메라와 마이크를 켠다. 떠나면 늦게 열린 기기도 끈다. */
export function useCamera(enabled: boolean): [Camera, () => void] {
  const [camera, setCamera] = useState<Camera>({ state: "asking" });
  const [round, setRound] = useState(0);

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    const { signal } = controller;
    let stream: MediaStream | undefined;
    const close = () => {
      controller.abort();
      stream?.getTracks().forEach((track) => track.stop());
    };
    const lost = () => {
      if (signal.aborted) return;
      close();
      setCamera({ state: "off", help: LOST });
    };

    openDevices(VIDEO).then(
      ({ stream: opened, otherMic }) => {
        stream = opened;
        // 허용을 기다리는 사이에 떠났으면 카메라가 켜진 채로 남지 않게 한다.
        if (signal.aborted) return close();
        let mic = opened.getAudioTracks()[0];
        if (!mic || !opened.getVideoTracks()[0]) {
          close();
          return setCamera({ state: "off", help: HELP.NotFoundError });
        }
        let changing: "camera" | "mic" | undefined;
        let message: string | undefined;
        const show = () => {
          // 끊긴 뒤에 늦게 온 음소거 소식이 꺼진 카메라를 켜진 것으로 되돌리지 않게 한다.
          if (signal.aborted || !stream) return;
          const video = stream.getVideoTracks()[0];
          video.onended = () => {
            if (changing !== "camera" && video === stream?.getVideoTracks()[0])
              lost();
          };
          mic.onmute = show;
          mic.onunmute = show;
          mic.onended = lost;
          setCamera({
            state: "on",
            stream,
            video,
            changing,
            message,
            notify: (text) => {
              message = text;
              show();
            },
            flip,
            pickMic,
            micOn: !mic.muted,
            otherMic,
          });
        };
        const flip = async (target: Lens, send?: SendVideo) => {
          if (changing || signal.aborted || !stream) return;
          changing = "camera";
          message = undefined;
          show();
          try {
            if (!(await switchLens(stream, target, signal, send))) {
              message =
                "전환하지 못해 원래 카메라를 쓰고 있어요. 다시 시도해 주세요.";
            }
          } catch {
            return lost();
          }
          changing = undefined;
          show();
        };
        const pickMic = async (micId: string) => {
          if (changing || signal.aborted || !stream) return;
          changing = "mic";
          message = undefined;
          show();
          try {
            // 방송 전에 마이크를 골라도 맞춰 둔 카메라 방향과 줌은 그대로 둔다.
            const audio = await openDevices(false, micId);
            const next = audio.stream.getAudioTracks()[0];
            if (signal.aborted || !next) {
              audio.stream.getTracks().forEach((track) => track.stop());
              return lost();
            }
            mic.stop();
            mic = next;
            otherMic = audio.otherMic;
            stream = new MediaStream([stream.getVideoTracks()[0], mic]);
            try {
              localStorage.setItem(MIC_KEY, micId);
            } catch {
              console.warn("다음 방송에 쓸 마이크를 저장하지 못함");
            }
          } catch {
            message = "마이크를 바꾸지 못했어요. 연결을 확인해 주세요.";
          }
          changing = undefined;
          show();
        };
        show();
      },
      (error: Error) => {
        console.error("카메라를 켜지 못함:", error.name);
        if (!signal.aborted) {
          setCamera({ state: "off", help: HELP[error.name] ?? UNKNOWN });
        }
      },
    );
    return close;
  }, [enabled, round]);

  const retry = useCallback(() => {
    setCamera({ state: "asking" });
    setRound((value) => value + 1);
  }, []);
  return [camera, retry];
}

async function openDevices(
  video: MediaTrackConstraints | false,
  micId = storedMic(),
) {
  if (!window.isSecureContext) throw new DOMException("", "SecurityError");
  if (!navigator.mediaDevices?.getUserMedia)
    throw new DOMException("", "NotSupportedError");
  if (micId) {
    try {
      // exact가 아니면 크롬이 고른 것 대신 기본 마이크를 준다.
      const stream = await navigator.mediaDevices.getUserMedia({
        video,
        audio: { deviceId: { exact: micId } },
      });
      return { stream, otherMic: false };
    } catch (error) {
      // 고른 마이크를 뺐거나 다른 프로그램이 쓰고 있다. 그대로 두면 새로 고쳐도 같은 마이크만 열려 방송을 켤 수 없다.
      const { name } = error as Error;
      if (name === "NotAllowedError") throw error;
      console.warn("고른 마이크를 켜지 못해 기본 마이크로 엶:", name);
    }
  }
  const stream = await navigator.mediaDevices.getUserMedia({
    video,
    audio: true,
  });
  return { stream, otherMic: micId !== null };
}
