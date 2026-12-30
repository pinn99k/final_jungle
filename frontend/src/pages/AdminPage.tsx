import "./insights.css";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { BroadcastThumbnail } from "../broadcast/Poster";
import storefront from "../broadcast/salgu.webp";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { comma, koreanTime, won } from "../ui/format";
import { NextIcon, RefreshIcon, StudioIcon } from "../ui/icons";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";
import { SoonNote } from "../ui/Soon";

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
      <div className="mt-5 flex flex-wrap gap-2">
        <SoonNote feature="R-503">사건 확인 준비 중</SoonNote>
        <SoonNote feature="R-505">강제 종료 준비 중</SoonNote>
      </div>
    </div>
  );
}

// 공개 목록으로만 살핀다. 방송별 영상을 자동으로 틀거나 기업 전용 실적을 요청하지 않는다.
function LiveMonitor() {
  const { data, error, refetch, isRefetching, dataUpdatedAt } =
    useLiveBroadcasts();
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
      {data?.length ? (
        <MonitorList broadcasts={data} />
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

function MonitorList({ broadcasts }: { broadcasts: LiveBroadcast[] }) {
  return (
    <>
      <div
        aria-hidden
        className={`${ROW} monitor-labels sticky z-10 hidden bg-gray-50 py-3 text-caption-13 font-semibold text-gray-500 md:grid`}
      >
        <span>방송 · 쇼호스트</span>
        <span>대표 상품</span>
        <span>시작 시각</span>
      </div>
      <ul className="divide-y divide-gray-200 border-b border-gray-200 max-md:border-t">
        {broadcasts.map((broadcast) => (
          <li key={broadcast.id}>
            <MonitorRow broadcast={broadcast} />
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
      className={`group grid grid-cols-[minmax(0,1fr)_auto] items-center gap-y-1 py-3 hover:bg-gray-50 md:scroll-mt-10 lg:py-4 focus-visible:bg-brand-50 motion-safe:transition-colors ${ROW} ${FOCUS}`}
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
