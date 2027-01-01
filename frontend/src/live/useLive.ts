import { useCallback, useEffect, useRef, useState } from "react";
import { clock } from "./clock";
import { type Connection, type News, openRealtime } from "./realtime";

type Handler = (data: unknown) => void;

export type Live = {
  connection: Connection;
  /**
   * 듣기를 시작한 횟수. 처음 이어졌을 때와 끊겼다 다시 이어졌을 때 1씩 커진다. 그때마다 다시 읽어야 놓친 것이 없다.
   * Query로 읽는 값은 useReadAgain이 한다.
   */
  listening: number;
  /** 듣기를 마지막으로 시작한 때(clock). 없으면 0. */
  listeningAt: number;
  subscribe: (type: string, handler: Handler) => () => void;
  /** 이 방송에 보낸다. path는 docs/api.md 6장의 /pub/broadcasts/{id}/ 뒤에 오는 부분이다. */
  send: (path: string, body: object) => boolean;
};

/** 방송 화면 하나에 웹소켓 하나. 방송 화면이 한 번만 부르고, 영상·상품·채팅 자리가 나눠 쓴다. */
export function useLive(broadcastId: number): Live {
  const [connection, setConnection] = useState<Connection>("connecting");
  const [{ listening, listeningAt }, setListening] = useState({
    listening: 0,
    listeningAt: 0,
  });
  const handlers = useRef(new Map<string, Set<Handler>>());

  const realtime = useRef<ReturnType<typeof openRealtime>>(null);

  useEffect(() => {
    let lost = false;
    const opened = openRealtime(broadcastId, {
      onNews: ({ type, data }: News) =>
        handlers.current.get(type)?.forEach((handler) => handler(data)),
      onChange: (state) => {
        if (state === "lost") lost = true;
        setConnection(state);
      },
      onListening: () => {
        if (lost) {
          lost = false;
          window.dispatchEvent(new window.Event("salgu:live-restored"));
        }
        setListening((before) => ({
          listening: before.listening + 1,
          listeningAt: clock(),
        }));
      },
    });
    realtime.current = opened;
    return opened.close;
  }, [broadcastId]);

  const subscribe = useCallback((type: string, handler: Handler) => {
    const all = handlers.current;
    const same = all.get(type) ?? new Set();
    all.set(type, same.add(handler));
    return () => {
      same.delete(handler);
    };
  }, []);

  const send = useCallback(
    (path: string, body: object) => realtime.current?.send(path, body) ?? false,
    [],
  );

  return { connection, listening, listeningAt, subscribe, send };
}

/**
 * 한 종류의 소식을 듣는다. 예: useNews<Count>(live, "LIKES_CHANGED", setNews)
 *
 * 같은 소식이 두 번 오거나 거꾸로 올 수 있다. 버리는 기준은 docs/api.md 6장에 있다.
 */
export function useNews<T>(
  { subscribe }: Live,
  type: string,
  onNews: (data: T) => void,
) {
  const latest = useRef(onNews);
  useEffect(() => {
    latest.current = onNews;
  });
  useEffect(
    () => subscribe(type, (data) => latest.current(data as T)),
    [subscribe, type],
  );
}
