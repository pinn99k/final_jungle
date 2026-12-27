import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import type { BroadcastStatus } from "../api/broadcasts";
import { myBroadcastsQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { koreanTime } from "../ui/format";
import { LinkButton, Notice, PageTitle } from "../ui/parts";

const STATUS: Record<BroadcastStatus, string> = {
  SCHEDULED: "시작 전",
  LIVE: "방송 중",
  ENDED: "끝남",
};

/** 쇼호스트와 기업이 자기 방송을 고르는 화면. */
export function StudioPage() {
  const member = useMember();
  return (
    <>
      <PageTitle>내 방송</PageTitle>
      {member?.role === "COMPANY" && (
        <div className="mb-4 flex flex-wrap gap-2">
          <LinkButton to="/studio/live">지금 방송하기</LinkButton>
          <LinkButton to="/studio/new">쇼호스트에게 맡기기</LinkButton>
        </div>
      )}
      <MyBroadcasts />
    </>
  );
}

function MyBroadcasts() {
  const member = useMember();
  const { data: broadcasts, error, refetch } = useQuery(myBroadcastsQuery);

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
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  // 누구인지 알아야 어느 화면으로 보낼지 정한다.
  if (!broadcasts || member === undefined) return <Notice>불러오는 중</Notice>;
  if (member === null) {
    // 방송은 읽었으니 로그인은 되어 있다. 누구인지만 읽지 못했다.
    return (
      <Notice onRetry={() => location.reload()}>
        내 정보를 불러오지 못했어요.
      </Notice>
    );
  }
  if (broadcasts.length === 0) return <Notice>맡은 방송이 없어요.</Notice>;
  return (
    <ul className="mb-3 grid gap-2">
      {broadcasts.map(({ id, title, status, hostId, startedAt, endNote }) => (
        <li key={id}>
          {/* 켜고 끄는 것은 진행자만 하므로 맡긴 기업은 시청자 화면으로 간다. */}
          <Link
            to={
              status === "ENDED"
                ? `/broadcasts/${id}/report`
                : member.id === hostId
                  ? `/studio/${id}`
                  : `/broadcasts/${id}`
            }
            className="block rounded-lg border border-neutral-200 bg-white p-3 wrap-anywhere"
          >
            <b className="block">{title}</b>
            <span className="text-sm text-neutral-600">
              {STATUS[status]}
              {startedAt && ` · ${koreanTime(startedAt)}`}
              {status === "ENDED" && " · 리포트 보기"}
            </span>
            {endNote && (
              <span className="mt-1 block text-body-14">
                운영자가 방송을 끝냈어요. 이유: {endNote}
              </span>
            )}
          </Link>
        </li>
      ))}
    </ul>
  );
}
