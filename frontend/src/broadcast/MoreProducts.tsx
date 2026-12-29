import type { BroadcastProduct } from "../api/broadcasts";
import { won } from "../ui/format";
import { productName } from "../products/productCopy";
import { NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { isSoldOut } from "../order/useOrder";
import { BroadcastThumbnail } from "./Poster";

/** 표지에 방송 제목이 있을 때, 제목 자리에서 다른 상품을 바로 연다. */
export function MoreProducts({
  products,
  seller,
  currentId,
  onInspect,
  onList,
}: {
  products: BroadcastProduct[];
  seller: string;
  currentId?: number;
  onInspect: (id: number) => void;
  onList: () => void;
}) {
  const others = products
    .filter(({ id }) => id !== currentId)
    .toSorted((a, b) => Number(isSoldOut(a)) - Number(isSoldOut(b)));
  if (!others.length) return null;
  return (
    <div className="flex min-w-0 items-center gap-2 md:gap-4">
      <button
        type="button"
        onClick={onList}
        className={`flex min-h-11 shrink-0 items-center gap-1 text-caption-13 font-extrabold hover:text-brand-600 md:text-title-16 ${FOCUS}`}
      >
        {currentId == null ? "방송 상품" : "다른 상품"}
        <NextIcon className="size-3.5" />
      </button>
      <ul
        className="flex min-w-0 snap-x items-center gap-2 overflow-x-auto overscroll-x-contain py-1 [scrollbar-width:none] lg:gap-3"
        aria-label="이 방송의 다른 상품"
      >
        {others.map((p) => (
          <li key={p.id} className="shrink-0 snap-start">
            <button
              type="button"
              aria-haspopup="dialog"
              aria-label={`${p.name} 상품 정보 보기${isSoldOut(p) ? " (품절)" : ""}`}
              title={`${p.name} · ${won(p.price)}`}
              onClick={() => onInspect(p.id)}
              className="group relative flex size-11 items-center gap-2 overflow-hidden rounded-lg focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 lg:h-14 lg:w-[clamp(10.5rem,13vw,12rem)] lg:pr-2 lg:text-left lg:hover:bg-brand-50/50 motion-safe:transition-colors"
            >
              <span className="relative size-11 shrink-0 overflow-hidden rounded-lg bg-gray-50 lg:size-14">
                <BroadcastThumbnail
                  image={p.imageUrl}
                  className="size-full motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-105"
                />
                {isSoldOut(p) && (
                  <span className="absolute inset-0 grid place-items-center bg-white/50">
                    <span className="rounded bg-danger-soft px-1 py-0.5 text-caption-12 font-bold text-danger">
                      품절
                    </span>
                  </span>
                )}
              </span>
              <span className="hidden min-w-0 lg:block">
                <span className="block truncate text-caption-13 font-semibold group-hover:text-brand-600">
                  {productName(p.name, seller)}
                </span>
                <b className="block text-body-14 font-extrabold tabular-nums">
                  {won(p.price)}
                </b>
              </span>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
