import { Link } from "react-router";
import type { PublicShow } from "../api/showcase";
import { koreanTime } from "../ui/format";
import { ChannelProfileLink } from "./ChannelProfileLink";
import { BroadcastThumbnail } from "./Poster";
import { SolidPlay } from "./StageParts";

/** 방송 중인 항목이 먼저 온다. 녹화 준비 상태는 시청 화면에서 확인한다. */
export function ChannelFeature({
  show,
  seller,
}: {
  show: PublicShow;
  seller: boolean;
}) {
  const live = !show.endedAt;
  return (
    <section
      aria-label={live ? "방송 중" : "최근 방송"}
      className="group relative isolate grid overflow-hidden rounded-2xl bg-video text-white md:grid-cols-[46%_1fr]"
    >
      <BroadcastThumbnail
        image={show.imageUrl ?? undefined}
        className="absolute inset-0 -z-10 size-full opacity-15 blur-xs"
      />
      <div className="relative aspect-video overflow-hidden md:h-full md:w-full">
        <BroadcastThumbnail
          image={show.imageUrl ?? undefined}
          className="absolute inset-0 size-full"
        />
        <span
          className={`absolute top-3 left-3 rounded-md px-2 py-1 text-caption-13 font-extrabold md:top-4 md:left-4 ${live ? "bg-signal" : "bg-gray-900/80"}`}
        >
          {live ? "LIVE" : "다시보기"}
        </span>
      </div>
      <div className="flex min-w-0 flex-col justify-center p-4 min-[360px]:p-5 md:px-7 lg:px-11 lg:py-7">
        <p className="text-caption-13 font-extrabold text-brand-400 md:text-body-14">
          {live ? "지금 방송 중" : "최근 방송"}
        </p>
        <h2
          title={show.title}
          className="mt-1 line-clamp-2 text-heading-20 font-extrabold break-keep wrap-anywhere md:mt-2 md:text-heading-24 lg:text-heading-28"
        >
          <Link
            to={`/broadcasts/${show.id}`}
            aria-label={
              show.title + (live ? " 방송 들어가기" : " 전체 다시보기")
            }
            className="after:absolute after:inset-0 focus-visible:outline-none focus-visible:after:outline-2 focus-visible:after:-outline-offset-4 focus-visible:after:outline-white"
          >
            {show.title}
          </Link>
        </h2>
        <p className="mt-2 text-caption-13 text-gray-200 md:text-body-14">
          <time dateTime={show.startedAt}>{koreanTime(show.startedAt)}</time> ·
          상품 {show.productCount}개
        </p>
        <div className="@container mt-5 flex flex-wrap items-center gap-3 md:mt-6">
          <span className="inline-flex min-h-11 w-full shrink-0 @min-[26rem]:w-auto items-center justify-center gap-2 rounded-full bg-action px-4 text-body-14 font-extrabold text-action-ink motion-safe:transition-colors min-[360px]:px-5 min-[360px]:text-body-15 group-has-[h2_a:hover]:bg-action-strong">
            <SolidPlay />
            {live ? "방송 들어가기" : "전체 다시보기"}
          </span>
          <ChannelProfileLink show={show} seller={seller} featured />
        </div>
      </div>
    </section>
  );
}
