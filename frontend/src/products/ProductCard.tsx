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
};

/** 여러 상품을 늘어놓을 때의 상품 하나. 카드 전체를 누른다. */
export function ProductCard({
  product,
  onAir,
  to,
  onClick,
  seller,
  note,
}: Props) {
  const { name, imageUrl, price, soldOut } = product;
  return (
    <Link to={to} onClick={onClick} className={`group block ${FOCUS}`}>
      {/* 배지를 사진 위에 얹어, 배지가 있는 카드와 없는 카드의 이름과 가격이 같은 줄에 온다. */}
      <span className="relative mb-3 block">
        <img
          src={imageUrl}
          alt=""
          loading="lazy"
          className="aspect-square w-full bg-gray-100 object-cover"
        />
        <span className="absolute top-2 left-2">
          <Badges onAir={onAir} soldOut={soldOut} />
        </span>
      </span>
      {seller && (
        <span className="mt-1 block truncate text-caption-13 text-gray-500">
          {seller}
        </span>
      )}
      <span className="mt-1 line-clamp-2 text-body-15 wrap-anywhere group-hover:underline">
        {name}
      </span>
      <b className="block text-title-16 tabular-nums">{won(price)}</b>
      {note && (
        <span className="mt-1 block text-body-14 wrap-anywhere text-gray-500">
          {note}
        </span>
      )}
    </Link>
  );
}
