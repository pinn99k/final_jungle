import { type Ref, useRef, useState } from "react";
import { demoPalette } from "./demoPalette";
import type { DemoProduct } from "./demoTimeline";
import {
  SHEET,
  SHEET_BODY,
  SHEET_SCROLL,
  SheetHeader,
} from "../products/SheetHeader";
import { won } from "../ui/format";
import { Button } from "../ui/parts";

export function DemoLiveOffer({
  product,
  topic,
  hint,
  paused,
}: {
  product: DemoProduct;
  topic?: string;
  hint: string;
  paused: boolean;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  // 창을 연 사이에 다음 상품으로 넘어가도 누른 상품을 그대로 보인다.
  const [picked, setPicked] = useState(product);
  return (
    <>
      <div className="photo-facts flex h-20 items-center gap-2 px-3 min-[370px]:gap-3 md:px-4">
        {topic ? (
          <>
            <img
              src={product.image}
              alt=""
              className="size-12 shrink-0 rounded-lg object-cover min-[370px]:size-14 max-[340px]:size-10 max-md:landscape:hidden"
            />
            <div role="status" className="min-w-0">
              <p className="flex items-center gap-1.5 text-caption-12 font-extrabold photo-label">
                <span
                  aria-hidden
                  className="size-1.5 shrink-0 rounded-full bg-current"
                />
                <span className="truncate">
                  {paused ? "일시정지" : "지금 소개 중"} · {topic}
                </span>
              </p>
              <p className="truncate text-body-14 font-bold md:text-title-16">
                {product.name}
              </p>
              <b className="text-title-16 font-extrabold tabular-nums md:text-heading-20">
                {won(product.price)}
              </b>
            </div>
            <Button
              className="ml-auto min-h-12 shrink-0 whitespace-nowrap max-sm:px-3! md:min-h-14"
              aria-haspopup="dialog"
              aria-label={`${product.name} 모의 구매`}
              onClick={() => {
                setPicked(product);
                dialog.current?.showModal();
              }}
            >
              모의 구매
            </Button>
          </>
        ) : (
          <p role="status" className="text-body-14 font-semibold break-keep">
            {hint}
          </p>
        )}
      </div>
      <DemoPurchaseDialog
        ref={dialog}
        selected={picked}
        close={() => dialog.current?.close()}
      />
    </>
  );
}

/** 모의 방송과 AI 타임라인에서는 가격만 확인하고 주문을 만들지 않는다. */
export function DemoPurchaseDialog({
  ref,
  selected,
  close,
}: {
  ref: Ref<HTMLDialogElement>;
  selected?: DemoProduct;
  close: () => void;
}) {
  return (
    <dialog
      ref={ref}
      data-palette={demoPalette(selected)}
      aria-labelledby="demo-purchase-title"
      aria-describedby="demo-guide"
      onClick={({ currentTarget, target }) => {
        if (target === currentTarget) close();
      }}
      className={`${SHEET} md:max-w-120`}
    >
      <div className={SHEET_BODY}>
        <SheetHeader
          id="demo-purchase-title"
          title="모의 구매"
          onClose={close}
        />
        <div className={SHEET_SCROLL}>
          {selected && (
            <div className="flex items-center gap-4 md:gap-6">
              <img
                src={selected.image}
                alt=""
                className="aspect-square w-20 shrink-0 rounded-xl bg-gray-100 object-cover object-[50%_70%] md:w-28"
              />
              <div>
                <p className="text-body-14 font-bold photo-label">
                  {selected.seller}
                </p>
                <p className="mt-1 text-title-16 font-bold break-keep md:text-heading-20">
                  {selected.name}
                </p>
                <b className="mt-2 block text-heading-24 font-extrabold tabular-nums md:text-heading-28">
                  {won(selected.price)}
                </b>
              </div>
            </div>
          )}
          <p
            id="demo-guide"
            className="photo-facts mt-4 rounded-xl px-4 py-3 text-body-14 font-semibold break-keep"
          >
            모의 구매 화면이에요. 실제 주문이나 결제는 진행되지 않아요.
          </p>
        </div>
        <div className="px-4 pt-1 md:px-6">
          <Button className="min-h-12 w-full md:min-h-14" onClick={close}>
            방송으로 돌아가기
          </Button>
        </div>
      </div>
    </dialog>
  );
}
