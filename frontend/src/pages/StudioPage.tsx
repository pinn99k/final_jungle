import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import type { MyBroadcast } from "../api/broadcasts";
import { myBroadcastsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { SolidPlay } from "../broadcast/StageParts";
import { ReplayDeletion } from "../broadcast/ReplayDeletion";
import { ListFilter } from "../ui/ListFilter";
import { StatusBadge } from "../ui/Badges";
import { koreanTime } from "../ui/format";
import { NextIcon, StarFilledIcon, StudioIcon } from "../ui/icons";
import { FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 쇼호스트와 기업이 자기 방송을 고르는 화면. */
export function StudioPage() {
  const member = useMember();
  return (
    <div className="desk-page">
      <PageTitle
        action={
          member?.role === "COMPANY" && (
            <div className="grid w-full grid-cols-2 gap-2 sm:flex sm:w-auto">
              <LinkButton
                to="/studio/new"
                className="max-sm:px-1! max-[360px]:text-body-14!"
              >
                쇼호스트에게 맡기기
              </LinkButton>
              <LinkButton
                to="/studio/live"
                tone="primary"
                className="gap-2 max-sm:px-2!"
              >
                <StudioIcon className="size-5" />
                지금 방송하기
              </LinkButton>
            </div>
          )
        }
      >
        내 방송
      </PageTitle>
      <MyBroadcasts />
    </div>
  );
}

function MyBroadcasts() {
  const member = useMember();
  const {
    data: broadcasts,
    error,
    refetch,
  } = useQuery({ ...myBroadcastsQuery, refetchOnWindowFocus: true });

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
    <ListFilter
      label="방송 상태"
      items={broadcasts}
      filters={[
        { key: "live", name: "방송 중", accepts: (b) => b.status === "LIVE" },
        {
          key: "upcoming",
          name: "시작 전",
          accepts: (b) => b.status === "SCHEDULED",
        },
        { key: "ended", name: "종료", accepts: (b) => b.status === "ENDED" },
      ]}
    >
      {(visible) => (
        <ul aria-label="내 방송 목록" className="work-list studio-list">
          {visible.map((broadcast) => (
            <li
              key={broadcast.id}
              className="flex flex-wrap items-center sm:flex-nowrap"
            >
              <Row
                broadcast={broadcast}
                hosting={member.id === broadcast.hostId}
                company={member.role === "COMPANY"}
              />
              {broadcast.status === "ENDED" &&
                (broadcast.replayAvailable ||
                  (broadcast.hostId === member.id &&
                    broadcast.replay !== "NONE")) && (
                  <div className="ml-auto flex shrink-0 flex-wrap items-center justify-end gap-2 px-3 max-sm:pb-3">
                    {broadcast.replayAvailable && (
                      <LinkButton
                        className="gap-1.5 border-brand-100! bg-brand-50! px-3! text-body-14! text-brand-600! hover:bg-brand-100!"
                        tone="plain"
                        to={`/broadcasts/${broadcast.id}`}
                        aria-label={broadcast.title + " 다시보기"}
                      >
                        <SolidPlay />
                        다시보기
                      </LinkButton>
                    )}
                    {broadcast.hostId === member.id && (
                      <ReplayDeletion
                        id={broadcast.id}
                        title={broadcast.title}
                        replay={broadcast.replay}
                      />
                    )}
                  </div>
                )}
            </li>
          ))}
        </ul>
      )}
    </ListFilter>
  );
}

function Row({
  broadcast: { id, title, status, startedAt, endNote, stars },
  hosting,
  company,
}: {
  broadcast: MyBroadcast;
  /** 내가 진행한다. */
  hosting: boolean;
  company: boolean;
}) {
  const to = status === "ENDED" ? `/broadcasts/${id}/report` : `/studio/${id}`;
  const name =
    status === "ENDED"
      ? "리포트 보기"
      : !hosting
        ? "진행 화면 보기"
        : status === "LIVE"
          ? "이어서 진행하기"
          : "방송 준비하기";
  return (
    <Link
      to={to}
      className={`studio-row group min-w-0 grow max-sm:basis-full ${FOCUS}`}
    >
      <span className="studio-status">
        <StatusBadge status={status} />
      </span>
      <b className="studio-title" title={title}>
        {title}
      </b>
      <span className="studio-meta">
        {endNote && (
          <span className="basis-full text-body-14 text-gray-900">
            운영자가 방송을 끝냈어요. 이유: {endNote}
          </span>
        )}
        {company && <span>{hosting ? "직접 진행" : "쇼호스트 진행"}</span>}
        {startedAt && (
          <time dateTime={startedAt}>{koreanTime(startedAt)} 시작</time>
        )}
        {stars !== null && (
          <span className="studio-rating">
            <StarFilledIcon className="size-4 text-apricot" />
            평가 {stars}점
          </span>
        )}
      </span>
      <span className="row-link">
        {name}
        <NextIcon className="size-4" />
      </span>
    </Link>
  );
}
