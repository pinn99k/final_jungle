import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { type ApiError, readCsrfCookie } from "../api/client";
import { NOTIFICATIONS_KEY, UNREAD_COUNT_KEY } from "../api/queries";
import { watchSessionChange } from "../auth/sessionSync";

/**
 * 화면을 연 때의 세션. 다른 탭에서 로그인이나 로그아웃을 하면 changed가 참이 되고, 읽던 알림과 읽어 둔 알림을 버린다. 그래도
 * 이 탭의 회원은 새로 고칠 때까지 옛사람이다.
 */
export function useNotificationSession() {
  const queries = useQueryClient();
  const [token] = useState(readCsrfCookie);
  const [changed, setChanged] = useState(false);
  useEffect(
    () =>
      watchSessionChange(() => {
        setChanged(true);
        for (const queryKey of [NOTIFICATIONS_KEY, UNREAD_COUNT_KEY]) {
          void queries.cancelQueries({ queryKey });
          queries.removeQueries({ queryKey });
        }
      }),
    [queries],
  );
  return { token, changed };
}

/** 로그인이 풀렸거나 계정이 바뀌었다는 답. 앞서 받은 것도 더는 보이지 않는다. */
export const lostSession = (error: ApiError | null) =>
  error?.code === "UNAUTHORIZED" || error?.code === "FORBIDDEN";
