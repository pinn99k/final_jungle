import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import {
  CART_KEY,
  loseSession,
  NOTIFICATIONS_KEY,
  notificationSessionQuery,
  UNREAD_COUNT_KEY,
  WISH_IDS_KEY,
  WISHES_KEY,
} from "../api/queries";
import { watchSessionChange } from "../auth/sessionSync";

/**
 * 이 탭의 세션. 다른 탭에서 로그인이나 로그아웃을 했거나, 알림이나 장바구니를 묻다가 로그인이 풀렸거나 바뀐 것을 알면 lost에
 * 까닭이 들어간다. 상단 바와 알림, 장바구니 화면이 함께 본다. 그래도 이 탭의 회원은 새로 고칠 때까지 옛사람이다.
 */
export function useNotificationSession() {
  const queries = useQueryClient();
  const { data: session } = useQuery(notificationSessionQuery);
  useEffect(
    () =>
      watchSessionChange(() => {
        loseSession(queries, "FORBIDDEN");
        for (const queryKey of [
          NOTIFICATIONS_KEY,
          UNREAD_COUNT_KEY,
          CART_KEY,
          WISH_IDS_KEY,
          WISHES_KEY,
        ]) {
          void queries.cancelQueries({ queryKey });
          queries.removeQueries({ queryKey });
        }
      }),
    [queries],
  );
  return session;
}
