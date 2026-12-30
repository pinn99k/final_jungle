import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { readCsrfCookie } from "../api/client";
import {
  NOTIFICATIONS_KEY,
  notificationSessionQuery,
  UNREAD_COUNT_KEY,
} from "../api/queries";
import { watchSessionChange } from "../auth/sessionSync";

/**
 * 화면을 연 때의 세션. 다른 탭에서 로그인이나 로그아웃을 했거나, 알림을 묻다가 로그인이 풀렸거나 바뀐 것을 알면 lost에 까닭이
 * 들어간다. 상단 바와 알림 화면이 함께 본다. 그래도 이 탭의 회원은 새로 고칠 때까지 옛사람이다.
 */
export function useNotificationSession() {
  const queries = useQueryClient();
  const [token] = useState(readCsrfCookie);
  const { data: lost } = useQuery(notificationSessionQuery(token));
  useEffect(
    () =>
      watchSessionChange(() => {
        queries.setQueryData(
          notificationSessionQuery(token).queryKey,
          "FORBIDDEN",
        );
        for (const queryKey of [NOTIFICATIONS_KEY, UNREAD_COUNT_KEY]) {
          void queries.cancelQueries({ queryKey });
          queries.removeQueries({ queryKey });
        }
      }),
    [queries, token],
  );
  return { token, lost };
}
