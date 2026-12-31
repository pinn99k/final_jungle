import type { UseQueryResult } from "@tanstack/react-query";
import { useId, useMemo, useState } from "react";
import type { Broadcast, Scene, Timeline } from "../api/broadcasts";
import { productName } from "../products/productCopy";
import { elapsed } from "../ui/format";
import { NextIcon, RefreshIcon } from "../ui/icons";
import { FOCUS, Notice } from "../ui/parts";
import { isIntroduction, liveChapters, viewerTopic } from "./liveChapters";
import { BroadcastThumbnail } from "./Poster";
import { SceneButton } from "./SceneButton";

type Props = {
  broadcast: Broadcast;
  timeline: UseQueryResult<Timeline>;
  currentId?: number;
  scene?: Scene;
  onInspect: (id: number) => void;
  onOpen: (id: number, atMs?: number) => Promise<void>;
};

export function LiveTimeline({
  broadcast,
  timeline,
  currentId,
  scene,
  onInspect,
  onOpen,
}: Props) {
  const { companyNickname: seller, products, status } = broadcast;
  const live = status === "LIVE";
  const { data, error, refetch, isFetching } = timeline;
  const id = useId();
  const [expanded, setExpanded] = useState(() => new Set<number>());
  const groups = useMemo(
    () => liveChapters(data?.marks ?? [], expanded),
    [data?.marks, expanded],
  );
  const toggleDetails = (productId: number) => {
    setExpanded((before) => {
      const next = new Set(before);
      if (next.has(productId)) next.delete(productId);
      else next.add(productId);
      return next;
    });
  };
  if (!data && error)
    return <Notice onRetry={refetch}>타임라인을 불러오지 못했어요.</Notice>;
  if (!data) return <Notice>장면을 찾고 있어요.</Notice>;
  if (data.availability === "NONE")
    return <Notice>다시 볼 수 있는 장면이 없어요.</Notice>;
  if (!live && data.availability === "PREPARING")
    return <Notice onRetry={refetch}>녹화 영상을 준비하고 있어요.</Notice>;
  const hasTopics = data.marks.some((mark) => !isIntroduction(mark.topic));
  // 세부 시각을 접어도 해당 주제를 표시하되 첫 시각을 재생 중으로 바꾸지는 않는다.
  const playing = scene
    ? data.marks.filter(
        (mark) =>
          mark.productId === scene.productId &&
          mark.offsetMs === scene.offsetMs,
      )
    : [];
  const playingTitle = playing
    .filter((mark) => !isIntroduction(mark.topic))
    .map((mark) => mark.topic)
    .join(", ");
  return (
    <section aria-label="상품별 타임라인">
      <div className="flex min-h-11 items-center justify-between gap-2 border-b border-gray-200 bg-gray-50 pl-4 pr-2 text-caption-13 font-medium">
        <p className="min-w-0 break-keep text-gray-500">
          {error ? (
            "최근 장면을 불러오지 못했어요."
          ) : groups.size ? (
            <>
              <b className="mr-2 text-gray-900 tabular-nums">
                {hasTopics ? "주제별 목차" : "상품 목차"} · {groups.size}개 상품
              </b>
              시간을 눌러 재생하세요.
            </>
          ) : (
            "아직 기록된 목차가 없어요."
          )}
        </p>
        <button
          type="button"
          aria-label="타임라인 새로고침"
          aria-busy={isFetching}
          disabled={isFetching}
          onClick={() => refetch()}
          className={`grid size-11 shrink-0 place-items-center rounded-lg text-gray-500 hover:bg-gray-100 focus-visible:-outline-offset-2 ${FOCUS}`}
        >
          <RefreshIcon
            className={`size-4 ${isFetching ? "motion-safe:animate-spin" : ""}`}
          />
        </button>
      </div>
      <ol className="divide-y divide-gray-200">
        {products.map((product) => {
          const topics = groups.get(product.id);
          if (!topics) return null;
          const watching = scene?.productId === product.id;
          const current = live && currentId === product.id;
          const detailed = expanded.has(product.id);
          const listId = `${id}-topics-${product.id}`;
          return (
            <li key={product.id} className="pb-2">
              <div className="sticky top-0 z-10 flex min-h-16 min-w-0 items-center gap-2 bg-white px-4 pt-3 pb-2">
                <button
                  type="button"
                  aria-haspopup="dialog"
                  onClick={() => onInspect(product.id)}
                  className={`group flex min-w-0 flex-1 items-center gap-3 rounded-lg text-left ${FOCUS}`}
                >
                  <span className="work-thumbnail size-11 shrink-0">
                    <BroadcastThumbnail
                      image={product.imageUrl}
                      className="size-full"
                    />
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="flex items-center gap-1">
                      <span className="line-clamp-2 text-body-15 font-extrabold break-keep wrap-anywhere group-hover:underline">
                        {productName(product.name, seller)}
                      </span>
                      <NextIcon className="size-4 text-gray-500" />
                    </span>
                    {current && (
                      <span className="mr-2 inline-flex items-center gap-1.5 text-caption-12 font-extrabold text-signal">
                        <span className="size-1.5 rounded-full bg-current" />{" "}
                        지금 소개 중
                      </span>
                    )}
                    {watching && (
                      <span className="inline-flex max-w-full items-baseline gap-1 align-middle text-caption-12 font-bold text-brand-600 tabular-nums">
                        {playingTitle && (
                          <span className="truncate">{playingTitle}</span>
                        )}
                        <span className="shrink-0">
                          {elapsed(scene.offsetMs)} 재생 중
                        </span>
                      </span>
                    )}
                  </span>
                  <span className="sr-only">상품 정보</span>
                </button>
                {(topics.size > 1 || !topics.has("상품 소개")) && (
                  <button
                    type="button"
                    aria-expanded={detailed}
                    aria-controls={listId}
                    onClick={() => toggleDetails(product.id)}
                    className={`flex min-h-11 shrink-0 items-center gap-1 rounded-lg px-1 text-caption-13 font-bold text-gray-500 hover:text-brand-600 aria-expanded:text-brand-600 ${FOCUS}`}
                  >
                    <span className="sr-only">{product.name} </span>
                    {detailed ? "요약 목차" : "세부 목차"}
                    <NextIcon
                      className={`size-4 ${detailed ? "-rotate-90" : "rotate-90"}`}
                    />
                  </button>
                )}
              </div>
              <ul className="mx-3" id={listId}>
                {[...topics].map(([topic, times]) => {
                  const active =
                    watching &&
                    playing.some(
                      (mark) => viewerTopic(mark.topic, detailed) === topic,
                    );
                  const exact = watching && times.includes(scene.offsetMs);
                  return (
                    <li
                      data-active={active || undefined}
                      className={`chapter-row relative flex items-start rounded-xl pl-10 ${exact ? "bg-brand-50 text-brand-600" : "has-[button:enabled:hover]:bg-gray-50"}`}
                      key={topic}
                    >
                      {times.length > 1 && (
                        <span className="flex min-h-11 max-w-[42%] items-center text-body-14 font-semibold break-keep wrap-anywhere">
                          {topic}
                        </span>
                      )}
                      <div className="flex min-w-0 flex-1 flex-wrap justify-end gap-x-1">
                        {times.map((at) => (
                          <SceneButton
                            key={at}
                            product={product}
                            introduced
                            watching={watching && scene.offsetMs === at}
                            label={elapsed(at)}
                            topic={topic}
                            showTopic={times.length === 1}
                            onOpen={(id) => onOpen(id, at)}
                          />
                        ))}
                      </div>
                    </li>
                  );
                })}
              </ul>
            </li>
          );
        })}
      </ol>
      {hasTopics && (
        <p className="border-t border-gray-200 px-4 py-3 text-caption-13 text-gray-500">
          목차의 주제와 실제 설명이 다를 수 있어요.
        </p>
      )}
    </section>
  );
}
