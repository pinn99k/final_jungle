import { useCallback, useEffect, useState } from "react";

export type Camera =
  | { state: "asking" }
  | {
      state: "on";
      stream: MediaStream;
      /** 거짓이면 컴퓨터에서 마이크를 꺼 둔 것이다. */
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
};
const UNKNOWN =
  "카메라와 마이크를 켜지 못했어요. 연결을 확인한 뒤 다시 확인해 주세요.";
const LOST = "카메라나 마이크가 끊겼어요. 다시 연결한 뒤 다시 확인해 주세요.";

/** 고른 마이크. 방송 중에 새로 고쳐도 다른 마이크로 바뀌지 않게 이 브라우저에 남긴다. */
const MIC_KEY = "micId";

/**
 * 진행 화면에서 카메라와 마이크를 켠다. 다른 창에서 방송을 시작하거나 화면을 떠나면 끈다. 돌려주는 것은 카메라, 다시 켜기, 마이크 바꾸기다.
 */
export function useCamera(
  enabled: boolean,
): [Camera, () => void, (micId: string) => void] {
  const [camera, setCamera] = useState<Camera>({ state: "asking" });
  const [round, setRound] = useState(0);

  useEffect(() => {
    if (!enabled) return;
    let left = false;
    let stream: MediaStream | undefined;
    let closed = false;
    const close = () => {
      closed = true;
      stream?.getTracks().forEach((track) => track.stop());
    };

    openCamera().then(
      ({ stream: opened, otherMic }) => {
        stream = opened;
        // 허용을 기다리는 사이에 떠났으면 카메라가 켜진 채로 남지 않게 한다.
        if (left) return close();
        const mic = opened.getAudioTracks()[0];
        if (!mic) {
          close();
          return setCamera({ state: "off", help: HELP.NotFoundError });
        }
        const show = () => {
          // 끊긴 뒤에 늦게 온 음소거 소식이 꺼진 카메라를 켜진 것으로 되돌리지 않게 한다.
          if (closed) return;
          setCamera({
            state: "on",
            stream: opened,
            micOn: !mic.muted,
            otherMic,
          });
        };
        mic.onmute = show;
        mic.onunmute = show;
        opened.getTracks().forEach((track) => {
          track.onended = () => {
            if (closed) return;
            close();
            setCamera({ state: "off", help: LOST });
          };
        });
        show();
      },
      (error: Error) => {
        console.error("카메라를 켜지 못함:", error.name);
        if (!left) {
          setCamera({ state: "off", help: HELP[error.name] ?? UNKNOWN });
        }
      },
    );
    return () => {
      left = true;
      close();
    };
  }, [enabled, round]);

  const retry = useCallback(() => {
    setCamera({ state: "asking" });
    setRound((value) => value + 1);
  }, []);
  // '켜는 중'으로 바꾸지 않아 고르던 목록과 초점이 남는다.
  const pickMic = useCallback((micId: string) => {
    localStorage.setItem(MIC_KEY, micId);
    setRound((value) => value + 1);
  }, []);
  return [camera, retry, pickMic];
}

// https나 localhost가 아니면 mediaDevices가 없다. 그때도 실패한 약속으로 돌려준다.
async function openCamera() {
  // 시청자에게 가는 영상과 같은 가로 화면으로 찍는다.
  const video = { width: { ideal: 1280 }, height: { ideal: 720 } };
  const micId = localStorage.getItem(MIC_KEY);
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
