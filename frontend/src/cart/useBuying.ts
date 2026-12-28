import { useRef, useState } from "react";
import { useNavigate } from "react-router";
import type { ProductDetail } from "../api/products";
import {
  findOption,
  fullName,
  optionName,
  pickedAtFirst,
  type Picked,
  unpicked,
} from "../products/optionChoice";
import { useAddToCart } from "./useAddToCart";

/** 상품 화면에서 고르고, 담고, 산다(R-803, R-809, R-812). 구매도 장바구니를 거친다. 사기 전에 수량과 낼 돈을 거기서 본다. */
export function useBuying({ name, options, soldOut }: ProductDetail) {
  const navigate = useNavigate();
  const cart = useAddToCart();
  const [picked, setPicked] = useState(() => pickedAtFirst(options));
  const [problem, setProblem] = useState("");
  const picker = useRef<HTMLDivElement>(null);
  const option = findOption(options, picked);

  const put = (onAdded?: (optionId: number) => void) => {
    if (!option?.stock) {
      setProblem(
        option
          ? "방금 품절됐어요. 다른 것을 골라 주세요."
          : `${unpicked(options, picked)} 골라 주세요.`,
      );
      // 아래에 붙은 버튼을 눌렀으면 고르는 곳이 화면 밖에 있다. 이미 보이면 움직이지 않는다.
      picker.current?.scrollIntoView({ block: "nearest" });
      return;
    }
    const { id } = option;
    cart.add(
      { optionId: id, broadcastId: null },
      fullName({ name, optionName: optionName(option) }),
      () => onAdded?.(id),
    );
  };

  return {
    cart,
    options,
    soldOut,
    picked,
    pick: (next: Picked) => {
      setPicked(next);
      setProblem("");
    },
    /** 고르는 칸. 고르지 않고 누르면 여기로 온다. */
    picker,
    problem,
    /** 고른 것의 남은 수량. 고르기 전에는 모두 더한 것이다. */
    left: option?.stock ?? options.reduce((sum, { stock }) => sum + stock, 0),
    add: () => put(),
    buy: () => put((only) => navigate("/cart", { state: { only } })),
  };
}

export type Buying = ReturnType<typeof useBuying>;
