import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import type { AiStep } from "../api/aiBroadcasts";
import type { MyBroadcast } from "../api/broadcasts";
import { myBroadcastsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { StatusBadge } from "../ui/Badges";
import { koreanTime } from "../ui/format";
import { NextIcon, StarFilledIcon, StudioIcon } from "../ui/icons";
import { FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 쇼호스트와 기업이 자기 방송을 고르는 화면. */
export function StudioPage() {
  const member = useMember();
  return (
    <>
      <PageTitle
        action={
          (member?.role === "COMPANY" || member?.role === "SHOWHOST") && (
            <>
              <Link
                to="/broadcasts/comparison"
                className={`ml-auto inline-flex min-h-11 items-center gap-1 px-1 text-body-14 font-bold text-brand-600 hover:underline ${FOCUS}`}
              >
                성과 비교
                <NextIcon className="size-4" />
              </Link>
              {member.role === "COMPANY" && (
                <div className="grid w-full grid-cols-2 gap-2 sm:flex sm:w-auto">
                  <LinkButton
                    to="/studio/new"
                    className="max-sm:px-1! max-[360px]:text-body-14!"
                  >
                    쇼호스트에게 맡기기
                  </LinkButton>
                  <LinkButton to="/studio/ai/new" className="max-sm:px-1!">
                    AI에게 맡기기
                  </LinkButton>
                  <LinkButton
                    to="/studio/live"
                    tone="primary"
                    className="gap-2 max-sm:col-span-2 max-sm:px-2!"
                  >
                    <StudioIcon className="size-5" />
                    지금 방송하기
                  </LinkButton>
                </div>
              )}
            </>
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
          ? "만든 방송이 없어요. 직접 켜거나 쇼호스트나 AI에게 맡겨 보세요."
          : "맡은 방송이 없어요. 기업이 방송을 맡기면 여기에 나와요."}
      </Notice>
    );
  }
  return (
    <ul
      aria-label="내 방송 목록"
      className="divide-y divide-gray-200 border-y border-gray-200"
    >
      {broadcasts.map((broadcast) => (
        <li key={broadcast.id}>
          <Row
            broadcast={broadcast}
            hosting={member.id === broadcast.hostId}
            company={member.role === "COMPANY"}
          />
        </li>
      ))}
    </ul>
  );
}

/** AI에게 맡긴 방송이 켜지기 전까지. 승인한 방송의 상태는 시작 시각이다. */
const AI_STEPS: Record<AiStep, { state: string; action: string }> = {
  READING: { state: "AI가 상품을 읽고 있어요", action: "보기" },
  ASKING: { state: "답을 기다려요", action: "AI가 물은 것에 답하기" },
  WRITING: { state: "AI가 대본을 쓰고 있어요", action: "보기" },
  REVIEWING: { state: "승인을 기다려요", action: "대본 확인하기" },
  APPROVED: { state: "", action: "대본 보기" },
};

function Row({
  broadcast: { id, title, status, startedAt, ai, stars },
  hosting,
  company,
}: {
  broadcast: MyBroadcast;
  /** 내가 진행한다. */
  hosting: boolean;
  company: boolean;
}) {
  const to =
    status === "ENDED"
      ? `/broadcasts/${id}/report`
      : ai
        ? `/studio/ai/${id}`
        : `/studio/${id}`;
  const name =
    status === "ENDED"
      ? "리포트 보기"
      : ai
        ? status === "LIVE"
          ? "방송 보기"
          : AI_STEPS[ai.step].action
        : !hosting
          ? "진행 화면 보기"
          : status === "LIVE"
            ? "이어서 진행하기"
            : "방송 준비하기";
  // 승인한 AI 방송은 켜지기 전에도 시작할 때를 안다.
  const startsAt = startedAt ?? (ai?.step === "APPROVED" ? ai.startsAt : null);
  return (
    <Link
      to={to}
      className={`group grid grid-cols-[1fr_auto] items-center gap-x-3 gap-y-2 py-4 hover:bg-gray-50 motion-safe:transition-colors md:grid-cols-[5rem_minmax(0,1fr)_auto_8rem] md:gap-x-4 md:px-3 md:py-5 ${FOCUS}`}
    >
      <span className="flex justify-self-start">
        <StatusBadge status={status} />
      </span>
      <b
        title={title}
        className="col-span-2 line-clamp-2 min-w-0 text-title-16 font-extrabold break-keep wrap-anywhere md:col-span-1"
      >
        {title}
      </b>
      <span
        className={`col-span-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-caption-13 text-gray-500 max-md:empty:hidden md:col-span-1 md:w-42 md:flex-col md:items-start md:text-body-14 lg:flex-row lg:gap-x-5 ${company ? "lg:w-68" : ""}`}
      >
        {company && (
          <span className="lg:w-21">
            {ai ? "AI 진행" : hosting ? "직접 진행" : "쇼호스트 진행"}
          </span>
        )}
        {startsAt ? (
          <time
            dateTime={startsAt}
            className="whitespace-nowrap tabular-nums md:w-42"
          >
            {koreanTime(startsAt)} 시작
          </time>
        ) : (
          ai && <span className="md:w-42">{AI_STEPS[ai.step].state}</span>
        )}
        {stars !== null && (
          <span className="flex items-center gap-1 font-bold whitespace-nowrap text-gray-900 tabular-nums">
            <StarFilledIcon className="size-4 text-brand-600" />
            평가 {stars}점
          </span>
        )}
      </span>
      <span
        className={`col-start-2 row-start-1 inline-flex items-center justify-end gap-1 text-body-14 font-bold group-hover:underline group-focus-visible:underline md:col-start-4 ${status === "ENDED" ? "text-gray-500" : "text-brand-600"}`}
      >
        {name}
        <NextIcon className="size-4" />
      </span>
    </Link>
  );
}
