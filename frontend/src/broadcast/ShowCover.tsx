import { useEffect, useState, type ReactNode } from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import { NextIcon } from "../ui/icons";
import { Badges } from "../ui/Badges";
import type { Live } from "../live/useLive";
import { ViewerCount } from "./ViewerCount";
import { elapsed } from "../ui/format";
import storefront from "./salgu.webp";
import "./stage.css";
import "./showCover.css";

/** 시작 시각을 기준으로 그린다. 채팅과 상품은 매초 다시 그리지 않는다. */
export function LiveStamp({ startedAt }: { startedAt: string | null }) {
  const start = startedAt ? Date.parse(startedAt) : NaN;
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!Number.isFinite(start)) return;
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [start]);
  return (
    <span className="inline-flex shrink-0 items-center overflow-hidden rounded-md bg-white/95 text-caption-12 font-bold whitespace-nowrap text-gray-900 tabular-nums">
      <Badges onAir />
      {Number.isFinite(start) && (
        <span role="timer" aria-label="방송 경과 시간" className="px-2">
          {elapsed(Math.max(0, now - start))}
        </span>
      )}
    </span>
  );
}

/** 영상을 송출하지 않는 방송의 표지. 소개 상품이 바뀌어도 제목과 구매 자리는 움직이지 않는다. */
export function ShowCover({
  live,
  broadcast,
  presenter,
  product,
  onInspect,
  children,
}: {
  live: Live;
  children?: ReactNode;
  broadcast: Broadcast;
  presenter?: string;
  product?: BroadcastProduct;
  onInspect: (id: number) => void;
}) {
  const [failed, setFailed] = useState<string>();
  const photo =
    product?.imageUrl && product.imageUrl !== failed
      ? product.imageUrl
      : undefined;
  return (
    <div className="show-cover viewer-cover relative isolate flex w-full overflow-hidden">
      <div
        className={`cover-identity flex min-w-0 flex-col items-start justify-between py-[7cqh] pl-[5cqw] ${photo ? "flex-1" : "w-[46%]"}`}
      >
        <div className="relative z-10 flex items-center gap-1 pointer-events-none">
          <LiveStamp startedAt={broadcast.startedAt} />
          <ViewerCount key={live.listening} live={live} />
        </div>
        <div className="min-w-0 w-full pr-3">
          {!broadcast.companyId && (
            <p className="cover-shop flex min-w-0 gap-2 font-bold">
              <span className="truncate" title={broadcast.companyNickname}>
                {broadcast.companyNickname}
              </span>
              {presenter && (
                <span
                  className="max-w-[60%] shrink-0 truncate"
                  title={presenter}
                >
                  진행 {presenter}
                </span>
              )}
            </p>
          )}
          <h1
            className="cover-title mt-2 line-clamp-3 font-extrabold text-balance break-keep wrap-anywhere"
            title={broadcast.title}
          >
            {broadcast.title}
          </h1>
        </div>
        <p className="cover-label font-semibold">
          {children
            ? "AI 쇼호스트"
            : photo
              ? "상품 사진 표시 중"
              : "영상 없이 진행 중"}
        </p>
      </div>
      {product && photo ? (
        <button
          type="button"
          className="cover-photo group relative h-full overflow-hidden bg-white focus-visible:outline-2 focus-visible:-outline-offset-4 focus-visible:outline-brand-600"
          onClick={() => onInspect(product.id)}
          aria-label={`${product.name} 사진과 상품 정보 보기`}
          aria-haspopup="dialog"
        >
          <img
            key={photo}
            src={photo}
            onError={() => setFailed(photo)}
            alt=""
            fetchPriority="high"
            className="absolute inset-0 size-full object-contain"
          />
          <span className="cover-link absolute bottom-2 right-2 flex items-center gap-1 rounded-full bg-white px-3 py-2 text-caption-12 font-bold text-gray-900 lg:right-4 lg:bottom-4 lg:px-4 lg:py-3 lg:text-body-14">
            상품 보기 <NextIcon className="size-3.5" />
          </span>
        </button>
      ) : (
        <img
          className="absolute top-0 right-0 h-full w-[58%] object-contain"
          src={storefront}
          alt=""
        />
      )}
      {children}
    </div>
  );
}
