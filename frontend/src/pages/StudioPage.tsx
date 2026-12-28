import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import type { MyBroadcast } from "../api/broadcasts";
import { myBroadcastsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { StatusBadge } from "../ui/Badges";
import { koreanTime } from "../ui/format";
import { FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 쇼호스트와 기업이 자기 방송을 고르는 화면. */
export function StudioPage() {
  const member = useMember();
  return (
    <>
      <PageTitle
        action={
          (member?.role === "COMPANY" || member?.role === "SHOWHOST") && (
            <div className="flex flex-wrap gap-2">
              <LinkButton to="/broadcasts/comparison">성과 비교</LinkButton>
              {member.role === "COMPANY" && (
                <>
                  <LinkButton to="/studio/new">쇼호스트에게 맡기기</LinkButton>
                  <LinkButton to="/studio/live" tone="primary">
                    지금 방송하기
                  </LinkButton>
                </>
              )}
            </div>
          )
        }
      >
        내 방송
      </PageTitle>
      <MyBroadcasts />
    </>
  );
}

function MyBroadcasts() {
  const member = useMember();
  const { data: broadcasts, error, refetch } = useQuery(myBroadcastsQuery);

  if (error?.code === "UNAUTHORIZED") {
    return (
      <div className="text-center">
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LoginLink />
      </div>
    );
  }
  if (error?.code === "FORBIDDEN") {
    return <Notice>쇼호스트와 기업만 볼 수 있는 화면이에요.</Notice>;
  }
  if (!broadcasts && error)
    return <Notice onRetry={refetch}>{error.message}</Notice>;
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
  if (broadcasts.length === 0) {
    return (
      <Notice>
        {member.role === "COMPANY"
          ? "만든 방송이 없어요. 직접 켜거나 쇼호스트에게 맡겨 보세요."
          : "맡은 방송이 없어요. 기업이 방송을 맡기면 여기에 나와요."}
      </Notice>
    );
  }
  return (
    <ul className="divide-y divide-gray-200 border-y border-gray-200">
      {broadcasts.map((broadcast) => (
        <li key={broadcast.id}>
          <Row broadcast={broadcast} hosting={member.id === broadcast.hostId} />
        </li>
      ))}
    </ul>
  );
}

function Row({
  broadcast: { id, title, status, startedAt, endReason, endNote },
  hosting,
}: {
  broadcast: MyBroadcast;
  /** 내가 진행한다. */
  hosting: boolean;
}) {
  // 켜고 끄는 것은 진행자만 하므로 맡긴 기업은 시청자 화면으로 간다.
  const [to, name] =
    status === "ENDED"
      ? [`/broadcasts/${id}/report`, "리포트 보기"]
      : hosting
        ? [
            `/studio/${id}`,
            status === "LIVE" ? "이어서 진행하기" : "방송 준비하기",
          ]
        : [`/broadcasts/${id}`, "시청자 화면 보기"];
  return (
    <Link
      to={to}
      className={`flex flex-col gap-x-4 gap-y-2 py-4 sm:px-2 sm:flex-row sm:items-center hover:bg-gray-100 ${FOCUS}`}
    >
      <span className="min-w-0 flex-1 break-keep wrap-anywhere">
        <span className="flex items-center gap-2">
          <StatusBadge status={status} />
          {startedAt && (
            <span className="text-caption-13 text-gray-500 tabular-nums">
              {koreanTime(startedAt)}
            </span>
          )}
        </span>
        <b className="mt-1 line-clamp-2 text-title-16">{title}</b>
        {endNote && (
          <span className="mt-1 block text-body-14">
            운영자가 방송을 끝냈어요. 이유: {endNote}
          </span>
        )}
        {endReason === "PROFANITY" && (
          <span className="mt-1 block text-body-14">
            심한 욕설이 나와 방송이 끝났어요.
          </span>
        )}
      </span>
      <span className="text-body-14 underline">{name}</span>
    </Link>
  );
}
