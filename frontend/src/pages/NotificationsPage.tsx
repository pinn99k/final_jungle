import { ListLoading } from "../ui/Loading";
import { byDay } from "../notification/days";
import { useNow } from "../ui/useNow";
import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { useEffect } from "react";
import { Link } from "react-router";
import type { Member } from "../api/auth";
import { type Notification, readNotifications } from "../api/notifications";
import {
  noticeLost,
  notificationsQuery,
  unreadCountQuery,
} from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { NewNotificationBadge } from "../ui/Badges";
import { koreanTime, koreanDay } from "../ui/format";
import { MoreButton } from "../ui/MoreButton";
import { Button, FOCUS, Notice, PageTitle } from "../ui/parts";

/** 나에게 온 알림을 최근 것부터 보는 화면. 열면 화면에 뜬 것까지 읽은 것이 된다. */
export function NotificationsPage() {
  const member = useMember();
  if (member) return <Received member={member} />;
  return (
    <>
      <PageTitle>알림</PageTitle>
      {member === undefined ? (
        <ListLoading label="알림" photo={false} />
      ) : (
        <div className="text-center">
          <Notice>로그인해야 볼 수 있어요.</Notice>
          <LoginLink />
        </div>
      )}
    </>
  );
}

function Received({ member }: { member: Member }) {
  const queries = useQueryClient();
  const session = useNotificationSession();
  const list = useInfiniteQuery({
    ...notificationsQuery(member.id, session.token),
    enabled: !session.lost,
  });
  const { data, error, refetch, isFetching, isRefetchError } = list;
  const newest = data?.pages[0].notifications[0]?.id;
  const countQuery = unreadCountQuery(member.id, session.token);
  // 실패하면 상단 바의 수가 그대로 남고, 다시 열 때 또 보낸다.
  const { mutate: read, isSuccess: isRead } = useMutation({
    mutationFn: (upTo: number) =>
      noticeLost(queries, readNotifications(member.id, upTo)),
    onSuccess: async (left) => {
      // 읽기 전에 물은 수가 늦게 와서 되살아나지 않게 한다.
      await queries.cancelQueries(countQuery);
      queries.setQueryData(countQuery.queryKey, left);
    },
  });
  useEffect(() => {
    if (newest !== undefined) read(newest);
  }, [newest, read]);

  // 상단 바가 이미 30초마다 묻고 있어 여기서는 그 답을 함께 본다.
  const { data: left } = useQuery({
    ...countQuery,
    enabled: !session.lost,
    refetchInterval: false,
    refetchOnWindowFocus: false,
  });
  // 목록, 수, 읽음 가운데 하나라도 막히면 앞서 받은 알림도 숨긴다.
  if (session.lost) {
    return <Lost loggedOut={session.lost === "UNAUTHORIZED"} />;
  }
  const unread = left?.count ?? 0;
  // 뜬 것은 모두 읽었으니 남은 수는 목록을 읽은 뒤에 온 것이다.
  const hasNew = data && unread > 0 && (isRead || newest === undefined);
  const notifications = data?.pages.flatMap((page) => page.notifications);
  return (
    <>
      <PageTitle
        // 보던 목록이 밀리지 않게 제목 옆에 띄운다.
        action={
          hasNew && (
            <Button
              tone="plain"
              onClick={() => refetch()}
              disabled={isFetching}
            >
              새 알림 보기
            </Button>
          )
        }
      >
        알림
      </PageTitle>
      {isRefetchError && (
        <p role="alert" className="mb-3 text-body-14 text-danger">
          새 알림을 불러오지 못했어요. 다시 눌러 주세요.
        </p>
      )}
      {notifications ? (
        <List notifications={notifications} />
      ) : error ? (
        <Notice onRetry={refetch}>{error.message}</Notice>
      ) : (
        <ListLoading label="알림" photo={false} />
      )}
      <MoreButton {...list} what="알림" />
    </>
  );
}

/** 로그인이 풀렸거나 다른 탭에서 계정이 바뀌었다. 이 탭이 아는 회원과 달라 알림을 보일 수 없다. */
function Lost({ loggedOut }: { loggedOut: boolean }) {
  return (
    <>
      <PageTitle>알림</PageTitle>
      {loggedOut ? (
        <Notice action={<LoginLink />}>다시 로그인해 주세요.</Notice>
      ) : (
        <Notice
          action={
            <Button onClick={() => location.reload()}>새로 고치기</Button>
          }
        >
          로그인한 계정이 바뀌었어요.
        </Notice>
      )}
    </>
  );
}

function List({ notifications }: { notifications: Notification[] }) {
  const now = useNow(60000);
  if (notifications.length === 0) {
    return <Notice>아직 온 알림이 없어요.</Notice>;
  }
  return (
    <div className="space-y-7">
      {byDay(notifications, now).map(({ date, label, items }) => (
        <section key={date} aria-labelledby={"day-" + date}>
          <h2 id={"day-" + date} className="mb-2 text-title-16 font-extrabold">
            <time dateTime={date}>{label ?? koreanDay(date)}</time>
          </h2>
          <ul className="divide-y divide-gray-200 border-y border-gray-200">
            {items.map((notification) => (
              <li key={notification.id}>
                <Row notification={notification} />
              </li>
            ))}
          </ul>
        </section>
      ))}{" "}
    </div>
  );
}

const ROW = "block py-4 break-keep wrap-anywhere sm:px-2";

function Row({ notification }: { notification: Notification }) {
  const { message, createdAt, read } = notification;
  const to = placeOf(notification);
  const content = (
    <>
      {!read && <NewNotificationBadge />}
      <span className="mt-1 block text-body-15 font-medium">{message}</span>
      <span className="mt-1 block text-caption-13 text-gray-500">
        <time dateTime={createdAt}>{koreanTime(createdAt)}</time>
      </span>
    </>
  );
  if (!to) return <div className={ROW}>{content}</div>;
  return (
    <Link to={to} className={`${ROW} hover:bg-gray-100 ${FOCUS}`}>
      {content}
    </Link>
  );
}

/** 알림을 누르면 갈 곳. 모르는 종류는 글만 보인다. */
function placeOf({ kind, targetId }: Notification) {
  switch (kind) {
    case "PRODUCT_INQUIRY_ANSWERED":
      return `/inquiries/${targetId}`;
    case "RECRUITMENT_CLOSED":
      return `/recruitments/${targetId}`;
    default:
      return null;
  }
}
