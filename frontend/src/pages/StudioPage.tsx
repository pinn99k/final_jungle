import { type BroadcastStatus, fetchMyBroadcasts } from "../api/broadcasts";
import { Link } from "../app/router";
import { useMember } from "../auth/member";
import { koreanTime } from "../ui/format";
import { LinkButton, Notice, PageTitle, Todo } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

const STATUS: Record<BroadcastStatus, string> = {
  SCHEDULED: "시작 전",
  LIVE: "방송 중",
  ENDED: "끝남",
};

/** 쇼호스트와 기업이 자기 방송을 고르는 화면. */
export function StudioPage() {
  return (
    <>
      <PageTitle>내 방송</PageTitle>
      <MyBroadcasts />
      <Todo flow="플로우 10. 상품 올리고 방송 예약하기">방송 예약</Todo>
    </>
  );
}

function MyBroadcasts() {
  const member = useMember();
  const { data: broadcasts, error, reload } = useLoad(fetchMyBroadcasts);

  if (error?.code === "UNAUTHORIZED") {
    return (
      <>
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LinkButton to="/login">로그인</LinkButton>
      </>
    );
  }
  if (error?.code === "FORBIDDEN") {
    return <Notice>쇼호스트와 기업만 볼 수 있는 화면이에요.</Notice>;
  }
  if (error) return <Notice onRetry={reload}>{error.message}</Notice>;
  if (!broadcasts) return <Notice>불러오는 중</Notice>;
  if (broadcasts.length === 0) return <Notice>맡은 방송이 없어요.</Notice>;
  return (
    <ul className="mb-3 grid gap-2">
      {broadcasts.map(({ id, title, status, scheduledAt, startedAt }) => (
        <li key={id}>
          {/* 켜고 끄는 것은 쇼호스트만 하므로 기업은 시청자 화면으로 간다. */}
          <Link
            to={
              member?.role === "SHOWHOST"
                ? `/studio/${id}`
                : `/broadcasts/${id}`
            }
            className="block rounded-lg border border-neutral-200 bg-white p-3 wrap-anywhere"
          >
            <b className="block">{title}</b>
            <span className="text-sm text-neutral-600">
              {STATUS[status]} · {koreanTime(startedAt ?? scheduledAt)}
            </span>
          </Link>
        </li>
      ))}
    </ul>
  );
}
