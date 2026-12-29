import { useEffect, useState } from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import { NextIcon } from "../ui/icons";
import { Badges } from "../ui/Badges";
import { usePhotoTone } from "../products/usePhotoTone";
import { elapsed } from "../ui/format";
import { SignalRings } from "./SignalRings";
import presenter from "./presenter.webp";
import storefront from "./salgu.webp";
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
    <span className="inline-flex items-center overflow-hidden rounded-md bg-white/95 text-caption-12 font-bold text-gray-900 tabular-nums">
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
  broadcast,
  product,
  onInspect,
}: {
  broadcast: Broadcast;
  product?: BroadcastProduct;
  onInspect: (id: number) => void;
}) {
  const { tone, samplePhoto } = usePhotoTone(product?.imageUrl);
  return (
    <div
      data-palette={tone}
      className="show-cover relative isolate flex w-full overflow-hidden"
    >
      <div className="cover-dots" aria-hidden="true" />
      <SignalRings className="pointer-events-none absolute -bottom-[92%] -left-[18%] -z-10 h-[176%] text-white" />
      <div
        className={`flex min-w-0 flex-col items-start justify-between py-[5cqh] pl-[4.5cqw] ${product ? "flex-1" : "w-[46%]"}`}
      >
        <LiveStamp startedAt={broadcast.startedAt} />
        <div className="min-w-0 w-full pr-2">
          <p className="cover-shop font-bold photo-label">
            <span className="truncate">{broadcast.companyNickname}</span>
          </p>
          <h1
            className="cover-title mt-1 line-clamp-3 font-black text-pretty break-keep wrap-anywhere"
            title={broadcast.title}
          >
            {broadcast.title}
          </h1>
        </div>
        <p className="cover-label font-semibold photo-label">
          {product ? "상품 사진 표시 중" : "영상 없이 진행 중"}
        </p>
      </div>
      {product ? (
        <>
          <button
            type="button"
            className="cover-photo group relative h-full overflow-hidden bg-white focus-visible:outline-2 focus-visible:-outline-offset-4 focus-visible:outline-brand-600"
            onClick={() => onInspect(product.id)}
            aria-label={`${product.name} 사진과 상품 정보 보기`}
            aria-haspopup="dialog"
          >
            <img
              key={product.imageUrl}
              src={product.imageUrl}
              onLoad={samplePhoto}
              alt=""
              fetchPriority="high"
              className="absolute inset-0 size-full object-contain motion-safe:transition-transform motion-safe:duration-300 motion-safe:group-hover:scale-103"
            />
            <span className="absolute right-3 bottom-3 flex items-center gap-1 rounded-full bg-white/95 px-3 py-2 ring-1 ring-gray-900/5 text-caption-12 font-bold photo-label md:right-5 md:bottom-5">
              상품 보기 <NextIcon className="size-3.5" />
            </span>
          </button>
          <img
            className="cover-presenter pointer-events-none absolute"
            src={presenter}
            alt=""
            width="464"
            height="464"
          />
        </>
      ) : (
        <img
          className="absolute top-0 right-0 h-full w-[58%] object-contain"
          src={storefront}
          alt=""
        />
      )}
    </div>
  );
}
