import { TimelineAdmin } from "./TimelineAdmin";
import "./insights.css";
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";
import { SpeechControl } from "../admin/SpeechControl";
import { EndForm } from "../admin/EndForm";
import type {
  EndedBroadcast,
  EndedBroadcasts,
  WarningRecord,
} from "../api/admin";
import type { EndReason, LiveBroadcast, ReleasedBy } from "../api/broadcasts";
import { endedBroadcastsQuery, warningRecordsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { ReplayDeletion } from "../broadcast/ReplayDeletion";
import { BroadcastThumbnail } from "../broadcast/Poster";
import storefront from "../broadcast/salgu.webp";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { comma, koreanTime, won } from "../ui/format";
import { NextIcon, RefreshIcon, StudioIcon } from "../ui/icons";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";
import { SoonNote } from "../ui/Soon";

/** 가려 둔 동안에는 묻지 않고, 다시 보는 순간 바로 읽는다. */
const KEEP_FRESH = {
  refetchInterval: 10_000,
  refetchOnWindowFocus: true,
  refetchOnReconnect: true,
};

const END_REASON: Record<EndReason, string> = {
  HOST: "진행한 사람이 끝냄",
  OPERATOR: "운영자가 끝냄",
  TIME_LIMIT: "시간이 지나 저절로 끝남",
};

const KIND: Record<WarningRecord["kind"], string> = { PROFANITY: "비속어" };

const RELEASED: Record<ReleasedBy, string> = {
  CORRECTED: "바로잡아서 풀림",
  HOST: "쇼호스트가 직접 풂",
  LOST: "말을 들을 수 없어 저절로 풀림",
  ENDED: "방송이 끝남",
};

/** 운영자가 방송을 끝내고, 끝난 방송과 이유, 걸린 말을 보는 화면. */
export function AdminPage() {
  const member = useMember();
  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (!member)
    return (
      <Notice action={<LoginLink />}>운영자 계정으로 로그인해 주세요.</Notice>
    );
  if (member.role !== "ADMIN")
    return (
      <Notice action={<LinkButton to="/">첫 화면으로</LinkButton>}>
        운영자만 볼 수 있는 화면이에요.
      </Notice>
    );

  return (
    <div className="desk-page admin-page">
      <LiveMonitor />
      <TimelineAdmin />
      <div className="mt-5 flex flex-wrap gap-2">
        <SoonNote feature="R-503">사건 확인 준비 중</SoonNote>
      </div>
      <Ended />
    </div>
  );
}

// 공개 목록으로만 살핀다. 방송별 영상을 자동으로 틀거나 기업 전용 실적을 요청하지 않는다.
function LiveMonitor() {
  const { data, error, refetch, isRefetching, dataUpdatedAt } =
    useLiveBroadcasts();
  // 적는 동안 다른 사람이 끝내면 목록에서 빠진다. 적던 칸은 남아 있게 목록 밖에 둔다.
  const [ending, setEnding] = useState<LiveBroadcast>();
  const [result, setResult] = useState<string>();
  return (
    <section aria-labelledby="monitor-title">
      <PageTitle
        action={
          data && (
            <div className="flex items-center gap-3">
              {error ? (
                <p
                  role="status"
                  className="text-caption-13 font-bold text-warning"
                >
                  갱신 지연
                  <span className="max-md:sr-only">
                    {" "}
                    · {koreanTime(new Date(dataUpdatedAt).toISOString())} 기준
                  </span>
                </p>
              ) : (
                <span className="text-caption-13 text-gray-500">자동 갱신</span>
              )}
              <Button
                tone="plain"
                className="min-w-11 gap-1.5 px-3! text-body-14! motion-reduce:transition-none"
                title="새로고침"
                aria-busy={isRefetching}
                onClick={() => refetch({ cancelRefetch: false })}
              >
                <RefreshIcon
                  className={
                    isRefetching ? "size-4 motion-safe:animate-spin" : "size-4"
                  }
                />
                <span className="max-[360px]:sr-only">새로고침</span>
              </Button>
            </div>
          )
        }
      >
        방송 운영
      </PageTitle>
      <SpeechControl />
      <div className="mb-3 flex min-h-9 flex-wrap items-center justify-between gap-x-3">
        <h2
          id="monitor-title"
          className="flex items-center gap-2 text-heading-20 font-extrabold"
        >
          <StudioIcon className="size-6 text-signal" />
          방송 중
          {data && (
            <span
              className="text-signal tabular-nums"
              aria-live="polite"
              aria-atomic="true"
            >
              {comma(data.length)}
              <span className="sr-only">개 방송 중</span>
            </span>
          )}
        </h2>
      </div>
      <p role="status" className={result && "mb-3"}>
        {result}
      </p>
      {ending && (
        <EndForm
          broadcast={ending}
          onClose={(message) => {
            setResult(message);
            setEnding(undefined);
          }}
        />
      )}
      {data?.length ? (
        <MonitorList
          broadcasts={data}
          ending={ending !== undefined}
          onEnd={(broadcast) => {
            setResult(undefined);
            setEnding(broadcast);
          }}
        />
      ) : error ? (
        <Notice onRetry={data ? undefined : refetch}>
          방송 목록을 불러오지 못했어요. 잠시 뒤 다시 확인해 주세요.
        </Notice>
      ) : data ? (
        <div className="flex flex-col items-center border-t border-gray-200 py-14 text-center">
          <img src={storefront} alt="" className="mb-4 w-40" />
          <p className="text-title-16 font-bold">
            지금은 방송 중인 채널이 없어요.
          </p>
          <p className="mt-1 text-body-14 text-gray-500">
            방송이 시작되면 여기에 표시돼요.
          </p>
        </div>
      ) : (
        <Notice>방송 목록을 불러오고 있어요.</Notice>
      )}
    </section>
  );
}

type MonitorListProps = {
  broadcasts: LiveBroadcast[];
  /** 이미 한 방송의 이유를 적고 있다. */
  ending: boolean;
  onEnd: (broadcast: LiveBroadcast) => void;
};

function MonitorList({ broadcasts, ending, onEnd }: MonitorListProps) {
  return (
    <>
      <div
        aria-hidden
        className={`${ROW} monitor-labels sticky z-10 hidden bg-gray-50 py-3 text-caption-13 font-semibold text-gray-500 md:grid md:pr-35!`}
      >
        <span>방송 · 쇼호스트</span>
        <span>대표 상품</span>
        <span>시작 시각</span>
      </div>
      <ul className="divide-y divide-gray-200 border-b border-gray-200 max-md:border-t">
        {broadcasts.map((broadcast) => (
          <li
            key={broadcast.id}
            className="flex flex-wrap items-center justify-end gap-x-3 max-md:pb-3"
          >
            <MonitorRow broadcast={broadcast} />
            <Button
              tone="plain"
              className="min-w-28 px-3!"
              aria-label={`${broadcast.title} 방송 끝내기`}
              disabled={ending}
              onClick={() => onEnd(broadcast)}
            >
              방송 끝내기
            </Button>
            <Warnings broadcastId={broadcast.id} className="md:px-4" />
          </li>
        ))}
      </ul>
    </>
  );
}

const ROW =
  "gap-x-3 md:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)_9rem_5rem] md:px-4 lg:gap-x-6 lg:grid-cols-[minmax(0,1.5fr)_minmax(0,1fr)_10rem_6rem]";

function MonitorRow({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, hostNickname, product, startedAt } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group grid min-w-0 basis-full grid-cols-[minmax(0,1fr)_auto] items-center gap-y-1 py-3 hover:bg-gray-50 md:scroll-mt-10 lg:py-4 focus-visible:bg-brand-50 motion-safe:transition-colors md:flex-1 ${ROW} ${FOCUS}`}
    >
      <span className="flex min-w-0 items-center gap-3 max-md:col-span-full md:gap-4">
        <span className="work-thumbnail size-14 shrink-0 lg:size-17">
          <BroadcastThumbnail
            image={product?.imageUrl}
            className="size-14 shrink-0 rounded-xl lg:size-17"
          />
        </span>
        <span className="min-w-0">
          <b
            title={title}
            className="line-clamp-2 text-title-16 font-extrabold break-keep wrap-anywhere group-hover:text-brand-600"
          >
            {title}
          </b>
          <span className="mt-1 block truncate text-body-14 text-gray-500">
            <span className="sr-only">쇼호스트 </span>
            {hostNickname}
          </span>
        </span>
      </span>
      <span className="min-w-0 text-body-14 max-md:col-span-full max-md:flex max-md:gap-2 max-md:pl-17">
        {product ? (
          <>
            <span className="sr-only">대표 상품 </span>
            <span title={product.name} className="block truncate font-medium">
              {product.name}
            </span>
            <b className="block shrink-0 tabular-nums">{won(product.price)}</b>
          </>
        ) : (
          <span className="text-gray-500">등록한 상품 없음</span>
        )}
      </span>
      <time
        dateTime={startedAt}
        className="text-caption-13 text-gray-500 tabular-nums min-[380px]:max-md:pl-17 md:text-body-14 break-keep"
      >
        {koreanTime(startedAt)}
        <span className="md:sr-only max-[380px]:sr-only"> 시작</span>
      </time>
      <span className="inline-flex items-center justify-self-end gap-1 whitespace-nowrap text-body-14 font-bold group-hover:text-brand-600">
        방송 보기{" "}
        <NextIcon className="size-4 motion-safe:transition-transform motion-safe:group-hover:translate-x-0.5" />
      </span>
    </Link>
  );
}

function Ended() {
  const query = useQuery({ ...endedBroadcastsQuery, ...KEEP_FRESH });

  return (
    <section aria-labelledby="ended" className="mt-10">
      <h2 id="ended" className="mb-3 text-heading-20 font-extrabold">
        끝난 방송
      </h2>
      <Loading query={query} />
      {query.data && <EndedList ended={query.data} />}
    </section>
  );
}

function EndedList({ ended }: { ended: EndedBroadcasts }) {
  if (ended === "UNAUTHORIZED") {
    return (
      <div className="text-center">
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LoginLink />
      </div>
    );
  }
  if (ended === "FORBIDDEN") {
    return <Notice>운영자만 볼 수 있는 화면이에요.</Notice>;
  }
  if (ended.length === 0) return <Notice>끝난 방송이 없어요.</Notice>;
  return (
    <ul className="divide-y divide-gray-200 border-y border-gray-200">
      {ended.map((broadcast) => (
        <EndedItem key={broadcast.id} broadcast={broadcast} />
      ))}
    </ul>
  );
}

function EndedItem({ broadcast }: { broadcast: EndedBroadcast }) {
  const { id, title, endedAt, endReason, endNote } = broadcast;
  return (
    <li className="py-3 wrap-anywhere md:px-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="min-w-0 grow basis-60">
          <b className="block text-title-16 font-extrabold break-keep">
            {title}
          </b>
          <span className="text-caption-13 text-gray-500">
            {koreanTime(endedAt)} · {END_REASON[endReason]}
          </span>
        </div>
        <ReplayDeletion id={id} title={title} replay={broadcast.replay} />
      </div>
      {endNote && <p className="mt-1 text-body-14">이유: {endNote}</p>}
      <Warnings broadcastId={id} />
    </li>
  );
}

/** 이 방송에서 소리를 끄게 한 말. 쇼호스트가 직접 푼 것이 잦으면 운영자가 방송을 끝낼지 정한다. */
function Warnings({
  broadcastId,
  className = "",
}: {
  broadcastId: number;
  className?: string;
}) {
  const { data, error } = useQuery({ ...warningRecordsQuery, ...KEEP_FRESH });
  if (!data && error) {
    return (
      <p
        role="status"
        className={`mt-1 basis-full text-body-14 text-warning ${className}`}
      >
        걸린 말을 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
      </p>
    );
  }
  const mine = Array.isArray(data)
    ? data.filter((each) => each.broadcastId === broadcastId)
    : [];
  if (mine.length === 0) return null;
  return (
    <details className={`mt-1 basis-full text-body-14 ${className}`}>
      <summary className={`min-h-11 cursor-pointer py-2.5 ${FOCUS}`}>
        걸린 말 {mine.length}번
        {mine.some((each) => !each.releasedAt) && (
          <b className="ml-2 text-danger">지금 소리가 꺼져 있어요</b>
        )}
      </summary>
      <ul className="grid gap-1">
        {mine.map((each, index) => (
          <li key={index}>
            {koreanTime(each.spokenAt)} · {KIND[each.kind]} “{each.word}” ·{" "}
            {each.releasedAt && each.releasedBy
              ? `${koreanTime(each.releasedAt)}에 ${RELEASED[each.releasedBy]}`
              : "아직 풀리지 않음"}
          </li>
        ))}
      </ul>
    </details>
  );
}

type Query = {
  data: unknown;
  error: { message: string } | null;
  refetch: () => void;
};

/** 읽는 중이거나 읽지 못했다고 알린다. 앞서 읽은 것이 있으면 그것을 두고 알린다. */
function Loading({ query: { data, error, refetch } }: { query: Query }) {
  if (data && error) {
    return (
      <p role="status" className="mb-3 text-body-14 text-warning">
        새로 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
      </p>
    );
  }
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  return data ? null : <Notice>불러오는 중</Notice>;
}
