import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";

type Loaded<T> = { data?: T; error?: ApiError };

/**
 * 화면을 열 때 한 번 읽고, again이 바뀌면 다시 읽는다. 다시 읽는 동안과 다시 읽지 못했을 때도 앞서 읽은 data는
 * 남는다.
 *
 * load는 useCallback으로 감싸거나 컴포넌트 밖에 둔다. 매번 새 함수를 주면 끝없이 다시 읽는다.
 */
export function useLoad<T>(load: () => Promise<T>, again: unknown = null) {
  const [state, setState] = useState<Loaded<T>>({});
  const [round, setRound] = useState(0);

  useEffect(() => {
    // 먼저 부른 답이 늦게 와서 새 답을 덮지 않게 한다.
    let stale = false;
    load().then(
      (data) => {
        if (!stale) setState({ data });
      },
      (error: ApiError) => {
        if (!stale) setState((before) => ({ ...before, error }));
      },
    );
    return () => {
      stale = true;
    };
  }, [load, round, again]);

  const reload = useCallback(() => setRound((value) => value + 1), []);
  return { ...state, reload };
}
