import { Link } from "react-router";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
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
  return (
    <Link to={to} onClick={onClick} className={`group block ${FOCUS}`}>
      {/* 흰 바탕의 사진도 테두리가 보이게 회색 칸에 곱한다. 배지를 사진 위에 얹어, 배지가 있는 카드와 없는 카드의 이름과 가격이 같은 줄에 온다. */}
      <span className="relative mb-3 block overflow-hidden rounded-lg bg-gray-100">
        <img
          src={imageUrl}
          alt=""
          loading="lazy"
          className={`aspect-square w-full object-cover mix-blend-multiply transition-transform duration-200 motion-safe:group-hover:scale-103 ${soldOut ? "opacity-45" : ""}`}
        />
        <span className="absolute top-2 left-2">
          <Badges onAir={onAir} />
        </span>
        {rank && (
          <b
            className={`absolute left-2 flex size-8 items-center justify-center rounded-full bg-black/50 text-body-14 text-white tabular-nums ${soldOut ? "bottom-11" : "bottom-2"}`}
          >
            {rank}
          </b>
        )}
        {soldOut && (
          <b className="absolute inset-x-0 bottom-0 bg-gray-900/75 text-center text-caption-13 leading-9 font-bold text-white">
            품절
          </b>
        )}
      </span>
      {seller && (
        <span className="block truncate text-caption-12 font-bold">
          {seller}
        </span>
      )}
      <span className="mt-1 line-clamp-2 text-body-14 break-keep wrap-anywhere">
        {name}
      </span>
      <b
        className={`mt-1 block text-title-16 font-extrabold tabular-nums ${soldOut ? "text-soldout" : ""}`}
      >
        {won(price)}
      </b>
      {note && (
        <span className="mt-1 block text-caption-13 wrap-anywhere text-gray-600">
          {note}
        </span>
      )}
    </Link>
  );
}
