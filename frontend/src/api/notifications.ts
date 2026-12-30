import { fetchMe } from "./auth";
import { ApiError, csrfHeader, get, post, readCsrfCookie } from "./client";
import { readInSameSession } from "../notification/sameSession";
import {
  readMyOrdersWithGuard as readWithGuard,
  type ReadMyOrdersOptions as ReadOptions,
} from "../order/myOrdersGuard";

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

/** 읽기 전후에 memberId의 세션이 그대로인지 확인한다. 내 주문(orders.ts)과 같은 방법이다. */
const getOwn = <T>(memberId: number, path: string, options: ReadOptions) =>
  readWithGuard(
    memberId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) => get<T>(path, signal),
      createError: (code, message) => new ApiError(code, message),
    },
    options,
  );

/** 최근 것부터. 읽어도 읽음이 되지 않는다. */
export const fetchNotifications = (
  memberId: number,
  before: number | null,
  options: ReadOptions,
) =>
  getOwn<NotificationPage>(
    memberId,
    `/notifications${before === null ? "" : `?before=${before}`}`,
    options,
  );

const UNREAD_COUNT = "/notifications/unread-count";

export const fetchUnreadCount = (memberId: number, options: ReadOptions) =>
  getOwn<UnreadCount>(memberId, UNREAD_COUNT, options);

/** token이 누구의 것인지 이미 확인했을 때 쓴다. 30초마다 묻는데 그때마다 누구인지까지 물으면 요청이 세 배가 된다. */
export const fetchUnreadCountAgain = (token: string, signal: AbortSignal) =>
  readInSameSession(
    token,
    readCsrfCookie,
    () => get<UnreadCount>(UNREAD_COUNT, signal),
    () => new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
  );

/** memberId로 로그인해 있을 때만, 번호가 upTo와 같거나 작은 알림을 모두 읽은 것으로 한다. 남은 안 읽은 수가 온다. */
export async function readNotifications(memberId: number, upTo: number) {
  // 다른 탭에서 계정이 바뀌면 바뀐 사람이 보지 못한 알림이 읽음이 된다. 지원(recruitments.ts)처럼 토큰을 먼저 받고
  // 누구인지 묻는다.
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me === null) {
    throw new ApiError("UNAUTHORIZED", "로그인이 풀렸어요.");
  }
  if (me.id !== memberId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return post<UnreadCount>("/notifications/read", { upTo }, token);
}
