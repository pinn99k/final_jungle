import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { Link } from "react-router";
import { replaysQuery } from "../api/queries";
import type { PublicShow } from "../api/showcase";
import { koreanTime } from "../ui/format";
import { NextIcon, PrevIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { BroadcastThumbnail } from "./Poster";
import { ChannelProfileLink } from "./ChannelProfileLink";
import { ProfileLinks } from "./ProfileLinks";
import { SolidPlay } from "./StageParts";

function replayDeadline(end: string) {
  const until = Date.parse(end) + 7 * 24 * 60 * 60 * 1000;
  if (!Number.isFinite(until) || until <= Date.now()) return null;
  return (
    <span className="block text-caption-12 font-semibold text-gray-500">
      {koreanTime(new Date(until).toISOString())}까지 공개 예정
    </span>
  );
}

export function RecentReplays() {
  const { data, error, refetch } = useQuery(replaysQuery());
  if (!data && error)
    return (
      <button
        className={`mt-6 min-h-11 text-body-14 font-bold text-gray-500 hover:underline ${FOCUS}`}
        onClick={() => void refetch()}
      >
        다시보기 목록 다시 불러오기
      </button>
    );
  if (!data?.length) return null;
  return <ReplayList shows={data} heading="최근 방송 다시보기" />;
}

export function ReplayList({
  shows,
  heading,
  profileId,
}: {
  shows: PublicShow[];
  heading: string;
  profileId?: number;
}) {
  const track = useRef<HTMLUListElement>(null);
  const [arrows, setArrows] = useState({ prev: false, next: false });
  useEffect(() => {
    const el = track.current!;
    function measure() {
      const prev = el.scrollLeft > 1;
      const next = el.scrollLeft + el.clientWidth < el.scrollWidth - 1;
      setArrows((old) =>
        old.prev === prev && old.next === next ? old : { prev, next },
      );
    }
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    el.addEventListener("scroll", measure);
    return () => {
      observer.disconnect();
      el.removeEventListener("scroll", measure);
    };
  }, [shows.length]);
  function move(direction: number) {
    const el = track.current!;
    el.scrollBy({
      left: direction * el.clientWidth,
      behavior: matchMedia("(prefers-reduced-motion: reduce)").matches
        ? "instant"
        : "smooth",
    });
  }
  const arrow = `grid size-11 place-items-center rounded-full border border-gray-200 hover:enabled:bg-gray-100 disabled:text-gray-300 ${FOCUS}`;
  return (
    <section aria-label={heading} className="mt-8 min-w-0 md:mt-10">
      <div className="mb-3 flex min-h-11 items-center justify-between gap-2 md:mb-4">
        <h2 className="text-heading-20 font-extrabold sm:text-heading-24 md:text-heading-28">
          {heading}
        </h2>
        {(arrows.prev || arrows.next) && (
          <div className="flex shrink-0 gap-1.5">
            <button
              type="button"
              className={arrow}
              disabled={!arrows.prev}
              aria-label="이전 방송"
              onClick={() => move(-1)}
            >
              <PrevIcon className="size-5" />
            </button>
            <button
              type="button"
              className={arrow}
              disabled={!arrows.next}
              aria-label="다음 방송"
              onClick={() => move(1)}
            >
              <NextIcon className="size-5" />
            </button>
          </div>
        )}
      </div>
      <ul
        ref={track}
        className="-mx-1 grid snap-x snap-mandatory auto-cols-[78%] grid-flow-col gap-3 overflow-x-auto overscroll-x-contain scroll-px-1 px-1 py-1 [scrollbar-width:none] sm:auto-cols-[calc((100%-0.75rem)/2)] md:gap-5 md:auto-cols-[calc((100%-2.5rem)/3)] xl:auto-cols-[calc((100%-3.75rem)/4)]"
      >
        <ReplayItems shows={shows} profileId={profileId} />
      </ul>
    </section>
  );
}

export function ReplayItems({
  shows,
  profileId,
}: {
  shows: PublicShow[];
  profileId?: number;
}) {
  return (
    <>
      {shows.map((show) => (
        <li key={show.id} className="min-w-0 snap-start">
          <Link
            to={`/broadcasts/${show.id}`}
            className={`group block rounded-xl ${FOCUS}`}
          >
            <span className="relative block aspect-video overflow-hidden rounded-2xl">
              <BroadcastThumbnail
                image={show.imageUrl ?? undefined}
                className="absolute inset-0 size-full motion-safe:transition-transform motion-safe:group-hover:scale-105"
              />
              <span
                className={`absolute top-3 left-3 flex items-center gap-1 rounded-md px-2 py-1 text-caption-12 font-bold text-white ${show.endedAt ? "bg-gray-900/80" : "bg-signal"}`}
              >
                {show.endedAt ? (
                  <>
                    <SolidPlay />
                    다시보기
                  </>
                ) : (
                  "LIVE"
                )}
              </span>
            </span>
            <span className="mt-3 flex flex-wrap items-center gap-x-2 text-caption-13 font-medium text-gray-500">
              <time dateTime={show.startedAt}>
                {koreanTime(show.startedAt)}
              </time>
              <span>· 상품 {show.productCount}개</span>
            </span>
            <b
              className="mt-1 block truncate text-title-16 font-extrabold group-hover:underline"
              title={show.title}
            >
              {show.title}
            </b>
            {show.endedAt && replayDeadline(show.endedAt)}
          </Link>
          {profileId === undefined ? (
            <ProfileLinks show={show} />
          ) : (
            <ChannelProfileLink
              show={show}
              seller={show.companyId === profileId}
            />
          )}
        </li>
      ))}
    </>
  );
}
