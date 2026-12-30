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
import { clock } from "../live/clock";
import { type Live, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { mustRead, soundRule } from "./soundRule";

/** 말을 들을 수 없는 채로 이만큼 지나면 소리를 켠다. 소리가 영영 꺼진 채 남지 않게 한다. */
const LOST_MS = 30_000;
const DONE_MS = 10_000;
const RETRY_MS = 3_000;

/**
 * 위험한 말이 나와 소리를 꺼야 하는지. 기준은 서버이고, 화면을 새로 열거나 실시간 연결이나 영상을 다시 이으면 다시 읽는다.
 *
 * hears는 이 창이 말을 듣고 있는가다. 듣지 않으면 다른 창이 듣는지 서버에 묻는다. 아무도 듣지 않거나 서버와의 연결이
 * 끊기면 바로잡는 말을 알 수 없다.
 *
 * speechToText는 서버와 운영자가 모두 음성 감지를 켰는지이고, 방송을 아직 읽지 못했으면 undefined다. video는 영상이 지금 끊겨 있는지와
 * 마지막으로 다시 이은 때(없으면 0)다.
 */
export function useSpeechWarnings(
  id: number,
  live: Live,
  hears: boolean,
  speechToText: boolean | undefined,
  video: { lost: boolean; rejoinedAt: number },
) {
  const query = speechWarningsQuery(id);
  const [mountedAt] = useState(clock);
  // 이을 때마다 그 전에 읽은 것을 버린다. 끊긴 사이의 소식은 오지 않는다.
  const rejoinedAt = Math.max(live.listeningAt, video.rejoinedAt);
  const askedAt = Math.max(mountedAt, rejoinedAt);
  const { data } = useQuery({
    ...query,
    // 읽지 못하면 읽을 때까지 다시 묻는다.
    refetchInterval: ({ state }) =>
      mustRead(askedAt, state.data?.sentAt ?? 0) && RETRY_MS,
    refetchIntervalInBackground: true,
  });
  useReadAgain({ listening: rejoinedAt }, query.queryKey);
  const [news, setNews] = useState<SpeechWarnings>();
  const [done, setDone] = useState<ReleasedBy>();
  const arrive = (arrived: SpeechWarnings) => {
    setNews((before) =>
      before && before.version >= arrived.version ? before : arrived,
    );
    if (arrived.released) setDone(arrived.released);
  };
  const [newsAt, setNewsAt] = useState(0);
  useNews<SpeechWarnings>(live, "SPEECH_WARNINGS_CHANGED", (arrived) => {
    setNewsAt(clock());
    arrive(arrived);
  });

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

  const elsewhere = useQuery({
    ...speechListeningQuery(id),
    enabled: open.length > 0 && !hears,
    refetchInterval: RETRY_MS,
    refetchIntervalInBackground: true,
  });
  const [slowAt, setSlowAt] = useState(0);
  const [gaveUpAt, setGaveUpAt] = useState(0);
  const { caught, unread, unsure, soundOff } = soundRule({
    caught: open.length > 0,
    speechOff: speechToText === false,
    askedAt,
    readAt: Math.max(newsAt, data?.sentAt ?? 0),
    gaveUpAt,
    hears,
    // 묻지 못했으면 앞서 받은 답을 믿지 않는다.
    heardElsewhere: elsewhere.isSuccess && elsewhere.data.listening,
    lost: live.connection === "lost",
    videoLost: video.lost,
  });
  useEffect(() => {
    if (!unread) return;
    const slow = window.setTimeout(() => setSlowAt(clock()), RETRY_MS);
    const timer = window.setTimeout(() => {
      setGaveUpAt(clock());
      setDone("LOST");
    }, LOST_MS);
    return () => {
      clearTimeout(slow);
      clearTimeout(timer);
    };
  }, [unread, askedAt]);
  const giveUp = useEffectEvent(() => release(true));
  useEffect(() => {
    if (!unsure) return;
    const timer = window.setTimeout(() => giveUp(), LOST_MS);
    return () => clearTimeout(timer);
  }, [unsure]);

  useEffect(() => {
    if (!done || caught) return;
    const timer = window.setTimeout(() => setDone(undefined), DONE_MS);
    return () => clearTimeout(timer);
  }, [done, caught]);

  return {
    /** 풀리지 않은 말. 다시 이은 뒤로 30초 동안 알아내지 못했으면 비운다. */
    open: caught ? open : [],
    unsure,
    /** 걸린 말이 있는지 3초 넘게 알아내지 못해 소리를 내보내지 않고 있다. */
    unread: unread && slowAt > askedAt,
    /** 막 켜졌으면 그 까닭. */
    done: caught ? undefined : done,
    soundOff,
    release: () => release(false),
  };
}
