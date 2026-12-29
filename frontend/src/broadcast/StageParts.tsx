import type { ReactNode } from "react";
import { won } from "../ui/format";
import { NextIcon, PlayIcon, PrevIcon, UserIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { BroadcastThumbnail } from "./Poster";
import "./stage.css";

/** 목록이 큰 자리의 옆에 놓이는 너비. Tailwind의 lg와 같다. */
export const BESIDE = "(width >= 64rem)";

/** 큰 방송과 목록의 자리. 크기는 화면 폭에서만 정해져, 방송이 몇 개든 불러오는 중이든 아래가 밀리지 않는다. */
export function StageFrame({ children }: { children: ReactNode }) {
  return (
    <div className="-mx-4 -mt-4 grid grid-cols-[minmax(0,1fr)] gap-3 md:mx-0 md:mt-0 md:gap-4 lg:grid-cols-[minmax(0,1fr)_18rem] xl:grid-cols-[minmax(0,1fr)_20rem]">
      {children}
    </div>
  );
}

/** 큰 자리의 바탕. 누르는 카드와 끝난 방송, 불러오는 중이 같은 모양을 쓴다. */
export const STAGE_CARD =
  "block overflow-hidden bg-white md:rounded-2xl md:ring-1 md:ring-gray-200";

/** 영상이나 사진이 놓이는 곳. 세로 영상의 양옆은 같은 상품 사진을 흐리게 넓혀 채운다. */
export function StageScreen({
  image,
  title,
  byline,
  children,
}: {
  image?: string;
  title?: string;
  byline?: string;
  children?: ReactNode;
}) {
  return (
    <span className="stage-screen big-screen salgu-preview relative isolate block overflow-hidden bg-brand-600">
      {image && <img src={image} alt="" className="stage-backdrop" />}
      {children}
      {title && (
        <>
          <span className="stage-shade" />
          <span className="absolute inset-x-4 bottom-4 text-white min-[480px]:right-[58%] md:bottom-7 md:left-7">
            <b
              title={title}
              className="line-clamp-3 text-heading-24 font-black text-balance break-keep wrap-anywhere md:text-heading-28 xl:text-display-40"
            >
              {title}
            </b>
            {byline && (
              <span className="mt-1.5 flex items-center gap-1.5 text-body-14 font-semibold text-white/85 md:mt-3 md:text-title-16">
                <UserIcon className="size-4 shrink-0" />
                <span className="truncate">{byline}</span>
              </span>
            )}
          </span>
        </>
      )}
    </span>
  );
}

/** 큰 방송에서 지금 파는 상품. 오른쪽 끝에는 할 일 하나를 둔다. */
export function StageProduct({
  product,
  image,
  children,
}: {
  product?: { name: string; price: number } | null;
  image?: string;
  children?: ReactNode;
}) {
  return (
    <span className="flex h-20 items-center gap-3 px-4 max-md:border-b max-md:border-gray-200 md:px-5">
      {product && (
        <>
          <BroadcastThumbnail
            image={image}
            className="size-14 shrink-0 rounded-lg max-[350px]:hidden"
          />
          <span className="min-w-0 flex-1">
            <span
              title={product.name}
              className="block truncate text-body-14 font-semibold md:text-title-16"
            >
              {product.name}
            </span>
            <b className="block text-title-16 font-extrabold tabular-nums md:text-heading-20">
              {won(product.price)}
            </b>
          </span>
        </>
      )}
      <span className="ml-auto shrink-0">{children}</span>
    </span>
  );
}

/** 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */
export function EnterMark() {
  return (
    <span className="flex min-h-12 items-center gap-2 rounded-xl bg-action px-4 text-body-15 font-bold whitespace-nowrap text-white group-hover:bg-action-strong motion-safe:transition-colors md:px-8">
      <PlayIcon className="size-4" /> 방송 들어가기
    </span>
  );
}

/** 휴대폰에서 목록까지 내려가지 않고 큰 방송을 바꾼다. */
export function StageArrows({
  labels,
  onStep,
}: {
  labels: [string, string];
  onStep: (by: -1 | 1) => void;
}) {
  return (
    <div className="stage-arrows pointer-events-none absolute inset-x-2 flex items-center justify-between lg:hidden">
      {([-1, 1] as const).map((by, index) => (
        <button
          key={by}
          type="button"
          aria-label={labels[index]}
          onClick={() => onStep(by)}
          className={`pointer-events-auto grid size-11 place-items-center rounded-full bg-white/95 text-brand-600 active:bg-brand-50 ${FOCUS}`}
        >
          {by === -1 ? (
            <PrevIcon className="size-5" />
          ) : (
            <NextIcon className="size-5" />
          )}
        </button>
      ))}
    </div>
  );
}

/** 큰 방송 옆의 목록. 높이는 큰 자리를 따르고, 넘치는 방송은 안에서 넘긴다. */
export function StagePanel({
  title,
  count,
  note,
  label,
  className = "",
  foot,
  children,
}: {
  title: string;
  count?: string;
  note?: string;
  label: string;
  className?: string;
  /** 목록 아래에 늘 보이는 것. */
  foot?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <div
      className={`relative min-h-37 rounded-2xl bg-brand-600 text-white max-md:mx-4 ${className}`}
    >
      <div className="flex flex-col p-4 lg:absolute lg:inset-0 lg:px-3 lg:py-4">
        <div className="mb-2 flex shrink-0 items-center gap-2 lg:min-h-11 lg:px-2">
          <div className="flex min-w-0 flex-1 items-baseline gap-2 lg:block">
            <p className="flex shrink-0 gap-2 text-title-16 font-extrabold lg:text-heading-20">
              {title} <span className="tabular-nums">{count}</span>
            </p>
            {note && (
              <p className="truncate text-caption-13 font-medium text-white/85">
                {note}
              </p>
            )}
          </div>
          <Soon
            feature="R-207"
            className="border-white/60! px-3! text-body-14! text-white/85! max-lg:hidden!"
          >
            지난 방송
          </Soon>
        </div>
        <ul
          aria-label={label}
          className="stage-list -mx-4 flex snap-x snap-proximity scroll-px-4 gap-2 overflow-x-auto overscroll-x-contain px-4 lg:mx-0 lg:min-h-0 lg:flex-1 lg:snap-y lg:flex-col lg:gap-1 lg:overflow-x-hidden lg:overflow-y-auto lg:px-0"
        >
          {children}
        </ul>
        {foot}
      </div>
    </div>
  );
}

/** 목록 한 줄. 큰 자리에 떠 있는 것은 흰 바탕으로 뒤집는다. */
export const STAGE_ROW = `group flex h-20 w-full items-center gap-3 rounded-xl p-2 text-left hover:bg-white/12 aria-current:bg-white aria-current:text-gray-900 motion-safe:transition-colors max-lg:bg-white/12 focus-visible:outline-white! focus-visible:-outline-offset-2! aria-current:focus-visible:outline-gray-900! ${FOCUS}`;

export function StageRow({
  image,
  title,
  byline,
  price,
}: {
  image?: string;
  title: string;
  byline: string;
  price?: number;
}) {
  return (
    <>
      <BroadcastThumbnail
        image={image}
        className="size-16 shrink-0 rounded-lg"
      />
      <span className="flex min-w-0 flex-1 flex-col gap-1">
        <b
          title={title}
          className="line-clamp-2 text-body-14 font-bold break-keep wrap-anywhere"
        >
          {title}
        </b>
        <span className="flex min-w-0 items-center justify-between gap-2 text-caption-13">
          <span className="truncate text-white/85 group-aria-current:text-gray-500">
            {byline}
          </span>
          {price !== undefined && (
            <b className="shrink-0 font-extrabold tabular-nums">{won(price)}</b>
          )}
        </span>
      </span>
    </>
  );
}
