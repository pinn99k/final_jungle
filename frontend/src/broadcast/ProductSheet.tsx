import { useQuery } from "@tanstack/react-query";
import { useId, useLayoutEffect, useRef } from "react";
import type { BroadcastProduct } from "../api/broadcasts";
import { productQuery } from "../api/queries";
import { BuyButton } from "../order/BuyButton";
import { isSoldOut, type useOrder } from "../order/useOrder";
import { FactTable } from "../products/FactTable";
import { ProductDescription } from "../products/ProductDescription";
import { ProductFacts } from "../products/ProductFacts";
import type { OnModelReaction } from "../products/modelReaction";
import { ProductPhotos } from "../products/ProductPhotos";
import {
  additionalFeatures,
  descriptionParts,
  productName,
} from "../products/productCopy";
import {
  SheetHeader,
  SHEET,
  SHEET_BESIDE_VIDEO,
  SHEET_BODY,
  SHEET_SCROLL,
} from "../products/SheetHeader";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { ProductsIcon } from "../ui/icons";
import { Button } from "../ui/parts";

// 방송에서 바로 구매할 수 있으므로 원산지는 상품명과 같은 크기와 색으로 표시한다.
const PRODUCT_LABEL =
  "mt-1 text-title-16 break-keep wrap-anywhere md:text-heading-24 xl:text-heading-20";

type Props = {
  onReaction?: OnModelReaction;
  product: BroadcastProduct;
  modelUrl?: string;
  seller: string;
  order: ReturnType<typeof useOrder>;
  canBuy: boolean;
  count: number;
  onList: () => void;
  onClose: () => void;
};

/** 상품을 보는 일만으로 주문이 시작되지 않는다. 가격과 판매 여부는 방송의 상품을 따른다. */
export function ProductSheet({
  product,
  modelUrl,
  onReaction,
  seller,
  order,
  canBuy,
  count,
  onClose,
  onList,
}: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const info = useQuery({ ...productQuery(product.id), staleTime: 30_000 });
  const detail = info.data;
  const { intro, body } = descriptionParts(detail?.description ?? null);
  const pictures = [
    ...new Set([product.imageUrl, ...(detail?.extraImageUrls ?? [])]),
  ];
  const originId = useId();
  const more =
    detail && additionalFeatures(product, detail.features, detail.origin);
  const canAsk = canBuy || order.isUnknown(product.id);
  useLayoutEffect(() => {
    const box = dialog.current;
    box?.showModal();
    return () => box?.close();
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby="product-sheet"
      onClose={({ currentTarget }) => {
        if (!currentTarget.open) onClose();
      }}
      onClick={({ target, currentTarget }) => {
        if (target === currentTarget) onClose();
      }}
      className={`${SHEET} md:max-w-180 ${SHEET_BESIDE_VIDEO}`}
    >
      <div className={`${SHEET_BODY} xl:h-full xl:max-h-none`}>
        <SheetHeader id="product-sheet" title="상품 정보" onClose={onClose} />
        <section className={SHEET_SCROLL} aria-label="상품 상세" tabIndex={0}>
          <div className="grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)] items-start gap-4 md:gap-6 xl:grid-cols-1 xl:gap-4">
            <ProductPhotos
              onReaction={onReaction}
              compact
              name={product.name}
              urls={pictures}
              modelUrl={modelUrl}
            />
            <div>
              <div className="flex flex-wrap items-center gap-1 text-caption-13 font-bold wrap-anywhere photo-label md:text-body-15">
                {seller}
                <Badges soldOut={isSoldOut(product)} />
              </div>
              <h3 className={`${PRODUCT_LABEL} font-extrabold`}>
                {productName(product.name, seller)}
              </h3>
              {detail?.origin?.value && (
                <p className={PRODUCT_LABEL}>원산지 {detail.origin.value}</p>
              )}
              {detail?.origin && !detail.origin.value && (
                <button
                  type="button"
                  className="min-h-11 text-left text-body-14 break-keep wrap-anywhere underline underline-offset-4"
                  onClick={() => document.getElementById(originId)?.focus()}
                >
                  원산지는 ‘{detail.origin.label}’에 있어요
                </button>
              )}
              <p className="mt-2 text-heading-24 font-extrabold tabular-nums md:text-heading-28">
                {won(product.price)}
              </p>
              {intro && (
                <p className="mt-4 text-body-15 leading-relaxed break-keep wrap-anywhere max-md:hidden">
                  {intro}
                </p>
              )}
            </div>
          </div>
          {intro && (
            <p className="mt-4 text-body-15 leading-relaxed break-keep wrap-anywhere md:hidden">
              {intro}
            </p>
          )}
          <ProductFacts
            product={product}
            className="mt-5 gap-x-4 gap-y-2 rounded-xl bg-gray-50 px-4 py-3 text-body-14"
          />
          {info.isPending && (
            <p role="status" className="mt-4 text-body-14 text-gray-500">
              추가 정보를 불러오고 있어요.
            </p>
          )}
          {info.isError && (
            <p role="status" className="mt-3 text-body-14 text-warning">
              추가 정보를 불러오지 못했어요.{" "}
              <button
                type="button"
                className="min-h-11 underline"
                onClick={() => info.refetch()}
              >
                다시 불러오기
              </button>
            </p>
          )}
          {body && (
            <div className="mt-6">
              <ProductDescription text={body} />
            </div>
          )}
          {more && more.length > 0 && (
            <div className="mt-6">
              <h3 className="mb-3 text-title-16 font-extrabold">상품 사양</h3>
              <FactTable facts={more} />
            </div>
          )}
          {detail && detail.notices.length > 0 && (
            <div className="mt-6">
              <h3 className="mb-3 text-title-16 font-extrabold">
                필수 표기 정보
              </h3>
              <FactTable
                facts={detail.notices}
                anchor={
                  detail.origin
                    ? { label: detail.origin.label, id: originId }
                    : undefined
                }
              />
            </div>
          )}
        </section>
        <div className="flex shrink-0 gap-2 border-t border-gray-200 px-4 pt-3 md:px-6 md:pt-4">
          {count > 1 && (
            <Button
              tone="plain"
              className="min-h-12 shrink-0 gap-1.5 px-3! md:min-h-14 md:min-w-32"
              onClick={onList}
            >
              <ProductsIcon className="size-5 max-[360px]:hidden" /> 상품{" "}
              {count}개
            </Button>
          )}
          {canAsk ? (
            <BuyButton
              product={product}
              order={order}
              onOpening={onClose}
              withPrice
              className="min-h-12 min-w-0 flex-1 px-2! font-extrabold break-keep md:min-h-14"
            />
          ) : (
            <Button onClick={onClose} className="min-h-12 flex-1 md:min-h-14">
              닫기
            </Button>
          )}
        </div>
      </div>
    </dialog>
  );
}
