import { useState } from "react";
import { addToCart, type CartAdd } from "../api/cart";
import type { ApiError } from "../api/client";
import { useCartChange } from "./useCart";

/** 상품 화면과 방송에서 하나를 담는다. 담을 수 있는 사람인지는 서버가 정하고, 결과는 AddedBar가 알린다. */
export function useAddToCart() {
  const { mutate } = useCartChange();
  /** 마지막으로 온 답. 다시 담는 동안에도 남겨, 띠가 사라졌다 나오며 보던 것이 움직이지 않게 한다. */
  const [result, setResult] = useState<{
    name: string;
    /** 담은 뒤의 수량. 이미 담겨 있었으면 전의 수량 그대로다. */
    quantity?: number;
    error?: ApiError;
  }>();

  return {
    /** onAdded는 담겼을 때 부른다. 그사이 화면을 떠났거나 또 눌렀으면 부르지 않는다. */
    add: (
      item: Omit<CartAdd, "quantity">,
      name: string,
      onAdded?: () => void,
    ) => {
      mutate(
        { send: (token) => addToCart({ ...item, quantity: 1 }, token) },
        {
          onSuccess: ({ items }) => {
            const added = items.find(
              ({ optionId }) => optionId === item.optionId,
            );
            setResult({ name, quantity: added?.quantity });
            onAdded?.();
          },
          onError: (error) => setResult({ name, error }),
        },
      );
    },
    ...result,
  };
}
