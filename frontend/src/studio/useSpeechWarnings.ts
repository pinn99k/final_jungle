import { useQuery } from "@tanstack/react-query";
import { useEffect, useEffectEvent, useState } from "react";
import {
  type ReleasedBy,
  releaseSpeechWarnings,
  type SpeechWarnings,
} from "../api/broadcasts";
import type { ApiError } from "../api/client";
import {
  speechListeningQuery,
  speechWarningsQuery,
  TEMPORARY,
} from "../api/queries";
import { type Live, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { soundRule } from "./soundRule";

/** 말을 들을 수 없는 채로 이만큼 지나면 소리를 켠다. 소리가 영영 꺼진 채 남지 않게 한다. */
const LOST_MS = 30_000;
const DONE_MS = 10_000;
const RETRY_MS = 3_000;

/**
 * 위험한 말이 나와 소리를 꺼야 하는지. 기준은 서버이고, 소식을 놓쳤거나 화면을 새로 열면 다시 읽는다.
 *
 * hears는 이 창이 말을 듣고 있는가다. 듣지 않으면 다른 창이 듣는지 서버에 묻는다. 아무도 듣지 않거나 서버와의 연결이
 * 끊기면 바로잡는 말을 알 수 없다.
 */
export function useSpeechWarnings(id: number, live: Live, hears: boolean) {
  const query = speechWarningsQuery(id);
  const [mountedAt] = useState(Date.now);
  const { data, dataUpdatedAt, errorUpdateCount } = useQuery({
    ...query,
    // 읽지 못하면 읽을 때까지 다시 묻는다.
    refetchInterval: ({ state }) => state.dataUpdatedAt < mountedAt && RETRY_MS,
    refetchIntervalInBackground: true,
  });
  useReadAgain(live, query.queryKey);
  const [news, setNews] = useState<SpeechWarnings>();
  const [done, setDone] = useState<ReleasedBy>();
  const arrive = (arrived: SpeechWarnings) => {
    setNews((before) =>
      before && before.version >= arrived.version ? before : arrived,
    );
    if (arrived.released) setDone(arrived.released);
  };
  useNews(live, "SPEECH_WARNINGS_CHANGED", arrive);

  // 서버에 닿지 않아도 이 화면에서는 바로 켜고, 닿을 때까지 다시 알린다.
  const [releasing, setReleasing] = useState<{
    ids: number[];
    lost: boolean;
  }>();
  const [released, setReleased] = useState<number[]>([]);
  const onReleased = useEffectEvent(arrive);
  useEffect(() => {
    if (!releasing) return;
    let left = false;
    let timer: number | undefined;
    const send = () => {
      releaseSpeechWarnings(id, releasing).then(
        (now) => {
          if (left) return;
          onReleased(now);
          setReleasing(undefined);
        },
        ({ code }: ApiError) => {
          if (left) return;
          if (TEMPORARY.includes(code)) {
            timer = window.setTimeout(send, RETRY_MS);
          } else {
            setReleasing(undefined);
          }
        },
      );
    };
    send();
    return () => {
      left = true;
      clearTimeout(timer);
    };
  }, [id, releasing]);

  const now = data && (!news || data.version > news.version) ? data : news;
  const open = now?.open.filter((each) => !released.includes(each.id)) ?? [];
  const release = (lost: boolean) => {
    const ids = [...(releasing?.ids ?? []), ...open.map((each) => each.id)];
    setReleased((before) => [...before, ...ids]);
    setReleasing({ ids, lost });
    setDone(lost ? "LOST" : "HOST");
  };

  const off = open.length > 0;
  const elsewhere = useQuery({
    ...speechListeningQuery(id),
    enabled: off && !hears,
    refetchInterval: RETRY_MS,
    refetchIntervalInBackground: true,
  });
  const [gaveUp, setGaveUp] = useState(false);
  const { unread, unsure, soundOff } = soundRule({
    caught: off,
    read: news !== undefined || dataUpdatedAt >= mountedAt,
    gaveUp,
    hears,
    // 묻지 못했으면 앞서 받은 답을 믿지 않는다.
    heardElsewhere: elsewhere.isSuccess && elsewhere.data.listening,
    lost: live.connection === "lost",
  });
  useEffect(() => {
    if (!unread) return;
    const timer = window.setTimeout(() => {
      setGaveUp(true);
      setDone("LOST");
    }, LOST_MS);
    return () => clearTimeout(timer);
  }, [unread]);
  const giveUp = useEffectEvent(() => release(true));
  useEffect(() => {
    if (!unsure) return;
    const timer = window.setTimeout(() => giveUp(), LOST_MS);
    return () => clearTimeout(timer);
  }, [unsure]);

  useEffect(() => {
    if (!done || off) return;
    const timer = window.setTimeout(() => setDone(undefined), DONE_MS);
    return () => clearTimeout(timer);
  }, [done, off]);

  return {
    open,
    unsure,
    /** 걸린 말이 있는지 읽지 못해 소리를 내보내지 않고 있다. */
    unread: unread && errorUpdateCount > 0,
    /** 막 켜졌으면 그 까닭. */
    done: off ? undefined : done,
    soundOff,
    release: () => release(false),
  };
}
