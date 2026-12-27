import { useEffect, useState } from "react";
import { ApiError } from "../api/client";
import { openSpeech } from "../api/broadcasts";
import workletUrl from "./speechWorklet.js?url&no-inline";

const RETRY_MS = 3_000;
const SAMPLE_RATE = 16_000;
/** 5초치 소리. 이만큼 밀렸으면 끊긴 것이다. 브라우저가 알아채기를 기다리면 몇 분이 걸린다. */
const STUCK_BYTES = SAMPLE_RATE * 2 * 5;

/** 소리 처리를 켜는 데 이보다 오래 걸리면, 화면을 누르기 전에는 켜 주지 않는 브라우저다. */
const START_MS = 3_000;

const LOST = "지금 말을 확인하지 못하고 있어요.";
/** AI 엔진이 이 번호로 닫으면 다시 잇지 않는다 (docs/api.md 7장). */
const FINAL: Record<number, string> = {
  4002: "오늘 말을 확인할 수 있는 시간을 다 썼어요. 방송은 계속돼요.",
  4003: "다른 창에서 이 방송의 말을 확인하고 있어요.",
};

/**
 * 마이크 소리를 AI 엔진으로 보낸다. wanted가 참이고 소리가 있는 동안 보내고, 끊기면 다시 잇는다. 영상을 보내는 일과는
 * 따로 돌아서 여기서 무엇이 잘못돼도 방송은 그대로다.
 *
 * 돌려주는 것은 말을 확인하지 못하는 까닭이다. 확인하고 있거나, 말을 듣지 않는 서버이면 undefined다.
 */
export function useSpeech(
  id: number,
  stream: MediaStream | null,
  wanted: boolean,
): string | undefined {
  const [trouble, setTrouble] = useState<string>();

  useEffect(() => {
    if (!wanted || !stream) return;
    let left = false;
    let timer: number | undefined;
    let close = () => {};

    const fail = () => {
      close();
      if (left) return;
      setTrouble(LOST);
      clearTimeout(timer);
      timer = window.setTimeout(open, RETRY_MS);
    };

    const open = async () => {
      let context: AudioContext | undefined;
      let socket: WebSocket | undefined;
      close = () => {
        if (socket) socket.onclose = null;
        socket?.close();
        if (context?.state !== "closed") void context?.close();
      };
      try {
        const speech = await openSpeech(id);
        if (left || !speech) return;
        context = new AudioContext({ sampleRate: SAMPLE_RATE });
        await Promise.all([
          running(context),
          context.audioWorklet.addModule(workletUrl),
        ]);
        if (left) return close();
        const pieces = new AudioWorkletNode(context, "pieces", {
          channelCount: 1,
          channelCountMode: "explicit",
        });
        context.createMediaStreamSource(stream).connect(pieces);
        // 이어 두지 않으면 돌지 않는 브라우저가 있다. 내보내는 소리는 없다.
        pieces.connect(context.destination);

        const scheme = location.protocol === "https:" ? "wss" : "ws";
        const mine = new WebSocket(`${scheme}://${location.host}/stt-ws`);
        socket = mine;
        mine.onopen = () => mine.send(JSON.stringify(speech));
        mine.onmessage = () => {
          // 들을 준비가 됐다는 답이다. 다른 메시지는 오지 않는다.
          setTrouble(undefined);
          pieces.port.onmessage = ({ data }: MessageEvent<ArrayBuffer>) => {
            if (mine.bufferedAmount > STUCK_BYTES) return fail();
            mine.send(data);
          };
        };
        mine.onclose = ({ code }) => {
          if (!FINAL[code]) return fail();
          close();
          setTrouble(FINAL[code]);
        };
      } catch (error) {
        if (left) return close();
        // 끝난 방송, 풀린 로그인은 다시 해도 같다.
        const final = ["INVALID_STATE", "NOT_FOUND", "UNAUTHORIZED"];
        if (error instanceof ApiError && final.includes(error.code)) {
          return setTrouble(LOST);
        }
        console.error("말소리를 보내지 못함:", (error as Error).name);
        fail();
      }
    };
    // 개발 모드에서는 이 일이 곧바로 두 번 돈다. 표를 두 번 받으면 어느 것이 새 표인지 알 수 없다.
    timer = window.setTimeout(open);

    return () => {
      left = true;
      clearTimeout(timer);
      close();
      setTrouble(undefined);
    };
  }, [id, stream, wanted]);

  return trouble;
}

/** 멈춘 채로 이으면 소리 없이 받아쓰기 요금만 나간다. */
function running(context: AudioContext) {
  return new Promise<void>((resolve, reject) => {
    setTimeout(() => reject(new Error("소리 처리가 켜지지 않음")), START_MS);
    context.resume().then(resolve, reject);
  });
}
