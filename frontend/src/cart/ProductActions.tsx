import { useState } from "react";
import { useNavigate } from "react-router";
import type { ProductDetail } from "../api/products";
import { OptionPicker } from "../products/OptionPicker";
import {
  findOption,
  optionName,
  pickedAtFirst,
  unpicked,
  withOption,
} from "../products/optionChoice";
import { ChangeSignal } from "../ui/ChangeSignal";
import { comma, won } from "../ui/format";
import { CartIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import { WishButton } from "../wish/WishButton";
import type { useAddToCart } from "./useAddToCart";

type Props = {
  product: ProductDetail;
  cart: ReturnType<typeof useAddToCart>;
};

/** 상품 화면에서 색과 크기를 골라 담고 산다(R-803, R-809, R-812). 구매도 장바구니를 거친다. 사기 전에 수량과 낼 돈을 거기서 본다. */
export function ProductActions({ product, cart }: Props) {
  const navigate = useNavigate();
  const { name, options, soldOut } = product;
  const [picked, setPicked] = useState(() => pickedAtFirst(options));
  const option = findOption(options, picked);
  const left = (option ? [option] : options).reduce(
    (sum, { stock }) => sum + stock,
    0,
  );
  const put = (onAdded?: () => void) =>
    option &&
    cart.add(
      { optionId: option.id, broadcastId: null },
      withOption(name, optionName(option)),
      onAdded,
    );

  return (
    <div className="mt-5 grid gap-3">
      {options.length > 1 && (
        <OptionPicker options={options} picked={picked} onPick={setPicked} />
      )}
      {!soldOut && (
        <p
          aria-live="polite"
          className="text-body-14 text-gray-500 tabular-nums"
        >
          {option
            ? `${comma(left)}개 남음`
            : `${unpicked(options, picked)} 고르면 담을 수 있어요. 모두 ${comma(left)}개 남음`}
        </p>
      )}
      <div className="flex gap-2">
        <WishButton
          productId={product.id}
          productName={name}
          variant="detail"
        />
        <Button
          tone="plain"
          disabled={!option?.stock}
          onClick={() => put()}
          className="min-h-12 flex-1 gap-1.5 px-2! lg:min-h-14"
        >
          <CartIcon />
          장바구니 담기
        </Button>
        <Button
          disabled={!option?.stock}
          aria-label={soldOut || option?.stock === 0 ? "품절" : "구매"}
          aria-describedby={
            option && optionName(option) ? "buy-pick" : undefined
          }
          // 칠한 버튼은 하나다. 방송 중이면 '방송 들어가기'가 칠해져 있다.
          tone={product.broadcasts.length > 0 ? "plain" : "primary"}
          onClick={() =>
            put(() => navigate("/cart", { state: { only: option?.id } }))
          }
          className="min-h-14 min-w-0 flex-1 flex-col px-2! leading-tight"
        >
          {option?.stock && optionName(option) ? (
            <span
              id="buy-pick"
              className="block max-w-full truncate text-caption-12 font-medium"
            >
              {optionName(option)}
            </span>
          ) : null}
          <span>
            {soldOut || option?.stock === 0 ? (
              "품절"
            ) : option && optionName(option) ? (
              <>
                <ChangeSignal value={product.price}>
                  {won(product.price)}
                </ChangeSignal>{" "}
                구매
              </>
            ) : (
              "구매"
            )}
          </span>
        </Button>
      </div>
    </div>
  );
}
