import { fetchMe } from "./auth";
import { ApiError, csrfHeader, get, post } from "./client";

/** 나에게 온 알림 하나. */
export type Notification = {
  id: number;
  /** 알림의 종류. 서버가 먼저 배포되면 화면이 모르는 종류도 온다. */
  kind: string;
  /** 종류가 가리키는 것의 번호. */
  targetId: number;
  message: string;
  createdAt: string;
  read: boolean;
};

/** nextBefore는 이어서 읽을 때 보낼 번호. 더 없으면 null. */
export type NotificationPage = {
  notifications: Notification[];
  nextBefore: number | null;
};

export type UnreadCount = { count: number };

/** 최근 것부터. 읽어도 읽음이 되지 않는다. */
export const fetchNotifications = (before: number | null) =>
  get<NotificationPage>(
    `/notifications${before === null ? "" : `?before=${before}`}`,
  );

export const fetchUnreadCount = () =>
  get<UnreadCount>("/notifications/unread-count");

/** memberId로 로그인해 있을 때만, 번호가 upTo와 같거나 작은 알림을 모두 읽은 것으로 한다. 남은 안 읽은 수가 온다. */
export async function readNotifications(memberId: number, upTo: number) {
  // 다른 탭에서 계정이 바뀌면 바뀐 사람이 보지 못한 알림이 읽음이 된다. 지원(recruitments.ts)처럼 토큰을 먼저 받고
  // 누구인지 묻는다.
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me?.id !== memberId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return post<UnreadCount>("/notifications/read", { upTo }, token);
}
