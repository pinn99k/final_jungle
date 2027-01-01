import { ChangeSignal } from "../ui/ChangeSignal";
import { Link } from "react-router";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { productName } from "./productCopy";
import { useProductName } from "./useProductName";
import { FOCUS } from "../ui/parts";

import "./catalog.css";

type Props = {
  product: { name: string; imageUrl: string; price: number; soldOut: boolean };
  onAir?: boolean;
  to: string;
  onClick?: () => void;
  seller?: string;
  /** 가격 아래에 붙이는 한 줄. */
  note?: string;
  /** 몇 번째인지. */
  rank?: number;
};

/** 여러 상품을 늘어놓을 때의 상품 하나. 카드 전체를 누른다. */
export function ProductCard({
  product,
  onAir,
  to,
  onClick,
  seller,
  note,
  rank,
}: Props) {
  const { name, imageUrl, price, soldOut } = product;
  const displayName = productName(name, seller);
  const { ref, expanded, toggle } = useProductName(displayName);
  return (
    <div className="flex h-full min-w-0 flex-col items-start">
      <Link
        to={to}
        onClick={onClick}
        className={`product-card group flex w-full flex-1 flex-col rounded-xl ${FOCUS}`}
      >
        {/* 배지를 사진 위에 얹어, 배지가 있는 카드와 없는 카드의 이름과 가격이 같은 줄에 온다. */}
        <span className="product-art relative mb-3 block shrink-0 overflow-hidden bg-gray-100">
          <img
            src={imageUrl}
            alt=""
            loading="lazy"
            className={`aspect-square w-full object-cover ${soldOut ? "opacity-45" : ""}`}
          />
          <span className="absolute top-2 right-2">
            <Badges onAir={onAir} soldOut={soldOut} />
          </span>
          {rank && (
            <b className="product-rank absolute top-0 left-0 flex items-center justify-center text-title-16 font-extrabold italic text-white tabular-nums">
              {rank}
            </b>
          )}
        </span>
        {seller && (
          <span className="block truncate text-caption-13 font-bold text-gray-500">
            {seller}
          </span>
        )}
        <span
          title={displayName}
          ref={ref}
          className={`product-name ${expanded ? "" : "line-clamp-2"} text-body-15 font-semibold break-keep wrap-anywhere`}
        >
          {displayName}
        </span>
        <b className="product-price mt-auto block pt-1 text-title-16 font-extrabold tabular-nums md:text-heading-20">
          <ChangeSignal value={price}>{won(price)}</ChangeSignal>
        </b>
        {note && (
          <span className="mt-1 block text-caption-13 wrap-anywhere text-gray-500">
            {note}
          </span>
        )}
      </Link>
      {toggle}
    </div>
  );
}
