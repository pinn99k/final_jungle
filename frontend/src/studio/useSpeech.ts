import { useEffect, useState } from "react";
import { ApiError } from "../api/client";
import { openSpeech } from "../api/broadcasts";
import workletUrl from "./speechWorklet.js?url&no-inline";

const RETRY_MS = 3_000;
/** 오늘 들을 시간을 다 썼을 때 다시 묻는 간격. 자정이 지나면 다시 들을 수 있다. */
const SPENT_RETRY_MS = 60_000;
/** 들을 준비가 이보다 오래 걸리면 끊긴 것으로 본다. 화면을 누르기 전에는 소리를 켜 주지 않는 브라우저도 여기에 걸린다. */
const READY_MS = 10_000;
const SAMPLE_RATE = 16_000;
/** 5초치 소리. 이만큼 밀렸으면 끊긴 것이다. 브라우저가 알아채기를 기다리면 몇 분이 걸린다. */
const STUCK_BYTES = SAMPLE_RATE * 2 * 5;

const LOST = "지금 말을 확인하지 못하고 있어요.";
const SPENT = "오늘 말을 확인할 수 있는 시간을 다 썼어요. 방송은 계속돼요.";
const REPLACED =
  "이 창에서는 말을 확인하지 않고 있어요. 이 방송을 연 다른 창이 없으면 '여기서 확인하기'를 눌러 주세요.";
/** AI 엔진이 닫는 번호 (docs/api.md 7장). */
const SPENT_CODE = 4002;
const REPLACED_CODE = 4003;

/** 말을 확인하지 못하는 까닭. resume이 있으면 사람이 눌러야 다시 듣는다. */
type Trouble = { why: string; resume?: () => void };

/**
 * 마이크 소리를 AI 엔진으로 보낸다. wanted가 참이고 소리가 있는 동안 보내고, 끊기면 다시 잇는다. 영상을 보내는 일과는
 * 따로 돌아서 여기서 무엇이 잘못돼도 방송은 그대로다.
 *
 * serverListens는 말을 듣는 서버인가이고, 아직 모르면 undefined다. 듣지 않는 서버이면 아무 일도 하지 않고 아무 말도 하지
 * 않는다. 모를 때는 보내 보되, 듣는 서버인 것을 알기 전에는 실패해도 알리지 않는다.
 *
 * 두 번째 값은 지금 이 창이 듣고 있는가다.
 */
export function useSpeech(
  id: number,
  stream: MediaStream | null,
  wanted: boolean,
  serverListens: boolean | undefined,
): [Trouble | undefined, boolean] {
  const [trouble, setTrouble] = useState<Trouble>();
  const [hears, setHears] = useState(false);
  const [gotTicket, setGotTicket] = useState(false);
  const run = wanted && serverListens !== false;

  useEffect(() => {
    if (!run || !stream) return;
    let timer: number | undefined;
    let stop = () => {};

    const open = async () => {
      stop();
      let over = false;
      let context: AudioContext | undefined;
      let socket: WebSocket | undefined;
      stop = () => {
        over = true;
        setHears(false);
        clearTimeout(timer);
        socket?.close();
        if (context?.state !== "closed") void context?.close();
      };
      const fail = (why = LOST, retryMs = RETRY_MS) => {
        if (over) return;
        stop();
        setTrouble({ why });
        timer = window.setTimeout(open, retryMs);
      };
      timer = window.setTimeout(fail, READY_MS);

      try {
        // 표를 받으면 다른 창이 듣던 것이 끊긴다. 소리를 켤 수 있는 창만 표를 받는다.
        context = new AudioContext({ sampleRate: SAMPLE_RATE });
        await Promise.all([
          context.resume(),
          context.audioWorklet.addModule(workletUrl),
        ]);
        if (over) return;
        const speech = await openSpeech(id);
        if (over) return;
        if (!speech) {
          stop();
          return setTrouble(undefined);
        }
        setGotTicket(true);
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
          if (over) return;
          // 들을 준비가 됐다는 답이다. 다른 메시지는 오지 않는다.
          clearTimeout(timer);
          setTrouble(undefined);
          setHears(true);
          pieces.port.onmessage = ({ data }: MessageEvent<ArrayBuffer>) => {
            if (over) return;
            if (mine.bufferedAmount > STUCK_BYTES) return fail();
            mine.send(data);
          };
        };
        mine.onclose = ({ code }) => {
          if (over) return;
          if (code === SPENT_CODE) return fail(SPENT, SPENT_RETRY_MS);
          if (code !== REPLACED_CODE) return fail();
          // 저절로 다시 이으면 두 창이 서로 빼앗는다.
          stop();
          setTrouble({
            why: REPLACED,
            resume: () => {
              setTrouble({ why: LOST });
              void open();
            },
          });
        };
      } catch (error) {
        if (over) return;
        // 끝난 방송, 풀린 로그인은 다시 해도 같다.
        const final = ["INVALID_STATE", "NOT_FOUND", "UNAUTHORIZED"];
        if (error instanceof ApiError && final.includes(error.code)) {
          stop();
          return setTrouble({ why: LOST });
        }
        console.error("말소리를 보내지 못함:", (error as Error).name);
        fail();
      }
    };
    // 개발 모드에서는 이 일이 곧바로 두 번 돈다. 표를 두 번 받으면 어느 것이 새 표인지 알 수 없다.
    timer = window.setTimeout(open);

    return () => {
      clearTimeout(timer);
      stop();
      setTrouble(undefined);
    };
  }, [id, stream, run]);

  return [serverListens || gotTicket ? trouble : undefined, hears];
}
