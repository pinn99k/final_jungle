import { useState } from "react";
import { useNavigate } from "react-router";
import type { ProductDetail } from "../api/products";
import { OptionPicker } from "../products/OptionPicker";
import {
  findOption,
  fullName,
  optionName,
  pickedAtFirst,
  unpicked,
} from "../products/optionChoice";
import { FieldError } from "../ui/Field";
import { comma } from "../ui/format";
import { CartIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import type { useAddToCart } from "./useAddToCart";

type Props = {
  product: ProductDetail;
  cart: ReturnType<typeof useAddToCart>;
};

/** 상품 화면에서 고르고, 담고, 산다(R-803, R-809, R-812). 구매도 장바구니를 거친다. 사기 전에 수량과 낼 돈을 거기서 본다. */
export function ProductActions({ product, cart }: Props) {
  const navigate = useNavigate();
  const { name, options, soldOut } = product;
  const [picked, setPicked] = useState(() => pickedAtFirst(options));
  const [problem, setProblem] = useState("");
  const option = findOption(options, picked);
  const left =
    option?.stock ?? options.reduce((sum, { stock }) => sum + stock, 0);

  const put = (onAdded?: (optionId: number) => void) => {
    if (!option?.stock) {
      setProblem(
        option
          ? "방금 품절됐어요. 다른 것을 골라 주세요."
          : `${unpicked(options, picked)} 골라 주세요.`,
      );
      return;
    }
    const { id } = option;
    cart.add(
      { optionId: id, broadcastId: null },
      fullName({ name, optionName: optionName(option) }),
      () => onAdded?.(id),
    );
  };

  return (
    <>
      {!soldOut && (
        <p className="mt-1 text-body-14 text-gray-500 tabular-nums">
          {option?.stock === 0 ? "품절" : `${comma(left)}개 남음`}
        </p>
      )}
      <div className="mt-5 grid gap-4">
        <OptionPicker
          options={options}
          picked={picked}
          onPick={(next) => {
            setPicked(next);
            setProblem("");
          }}
        />
        {problem && <FieldError>{problem}</FieldError>}
        <div className="grid grid-cols-2 gap-2">
          <Button
            tone="plain"
            disabled={soldOut}
            onClick={() => put()}
            className="min-h-14 gap-1.5 px-2!"
          >
            <CartIcon />
            장바구니 담기
          </Button>
          <Button
            disabled={soldOut}
            onClick={() =>
              put((only) => navigate("/cart", { state: { only } }))
            }
            className="min-h-14"
          >
            {soldOut ? "품절" : "구매"}
          </Button>
        </div>
      </div>
    </>
  );
}
