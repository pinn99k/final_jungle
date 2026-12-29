import { Link } from "react-router";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { productName } from "./productCopy";
import { FOCUS } from "../ui/parts";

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

const RANKS = [
  "bg-brand-600 text-white",
  "bg-brand-400 text-gray-900",
  "bg-brand-100 text-gray-900",
];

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
  return (
    <Link
      to={to}
      onClick={onClick}
      className={`group flex h-full flex-col rounded-xl ${FOCUS}`}
    >
      {/* 배지를 사진 위에 얹어, 배지가 있는 카드와 없는 카드의 이름과 가격이 같은 줄에 온다. */}
      <span className="relative mb-3 block shrink-0 overflow-hidden rounded-xl bg-gray-100">
        <img
          src={imageUrl}
          alt=""
          loading="lazy"
          className={`aspect-square w-full object-cover motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-105 motion-safe:group-focus-visible:scale-105 ${soldOut ? "opacity-45" : ""}`}
        />
        <span className="absolute top-2 right-2">
          <Badges onAir={onAir} soldOut={soldOut} />
        </span>
        {rank && (
          <b
            className={`absolute top-0 left-0 flex size-8 items-center justify-center rounded-br-2xl text-title-16 font-black italic tabular-nums ${RANKS[rank - 1] ?? "bg-white/90 text-gray-900"}`}
          >
            {rank}
          </b>
        )}
      </span>
      {seller && (
        <span className="block truncate text-caption-13 font-bold text-gray-500">
          {seller}
        </span>
      )}
      <span className="mt-1 line-clamp-2 text-body-15 font-semibold break-keep wrap-anywhere group-hover:underline underline-offset-4">
        {displayName}
      </span>
      <b className="mt-auto block pt-1 text-title-16 font-extrabold tabular-nums md:text-heading-20">
        {won(price)}
      </b>
      {note && (
        <span className="mt-1 block text-caption-13 wrap-anywhere text-brand-600">
          {note}
        </span>
      )}
    </Link>
  );
}
