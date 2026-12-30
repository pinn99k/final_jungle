import { useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { BroadcastThumbnail } from "../broadcast/Poster";
import type { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { koreanTime, won } from "../ui/format";
import { NextIcon, StudioIcon } from "../ui/icons";
import { Button, FOCUS, Notice } from "../ui/parts";
import { EndForm } from "./EndForm";
import { Warnings } from "./Warnings";

// 공개 목록으로만 살핀다. 방송별 영상을 자동으로 틀거나 기업 전용 실적을 요청하지 않는다.
export function LiveMonitor({
  query,
}: {
  query: ReturnType<typeof useLiveBroadcasts>;
}) {
  const { data, error, refetch } = query;
  // 적는 동안 다른 사람이 끝내면 목록에서 빠진다. 적던 칸은 남아 있게 목록 밖에 둔다.
  const [ending, setEnding] = useState<LiveBroadcast>();
  const [result, setResult] = useState<string>();
  return (
    <section aria-label="방송 중">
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
          <StudioIcon className="mb-3 size-8 text-gray-500" />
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
        className={`${ROW} sticky z-10 hidden bg-gray-50 py-3 text-caption-13 font-semibold text-gray-500 md:grid md:pr-35! top-16 max-lg:top-28 border-y border-gray-200`}
      >
        <span>방송 · 쇼호스트</span>
        <span>대표 상품</span>
        <span>시작 시각</span>
        <span>시청</span>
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
      className={`group grid min-w-0 basis-full grid-cols-[minmax(0,1fr)_auto] items-center gap-y-1 py-3 hover:bg-gray-50 scroll-mt-40 focus-visible:bg-brand-50 motion-safe:transition-colors md:flex-1 ${ROW} ${FOCUS}`}
    >
      <span className="flex min-w-0 items-center gap-3 max-md:col-span-full md:gap-4">
        <span className="size-14 shrink-0">
          <BroadcastThumbnail
            image={product?.imageUrl}
            className="size-14 shrink-0 rounded-xl"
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
            <span className="tabular-nums">#{id}</span> ·{" "}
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
