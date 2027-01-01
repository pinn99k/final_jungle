import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { cartQuery } from "../api/queries";
import { cartFlight } from "./cartFlight";
import { useEffect, useState } from "react";
import { addToCart, type CartAdd } from "../api/cart";
import type { ApiError } from "../api/client";
import { useCartChange } from "./useCart";

/** 상품 화면과 방송에서 하나를 담는다. 담을 수 있는 사람인지는 서버가 정하고, 결과는 AddedBar가 알린다. */
export function useAddToCart() {
  const client = useQueryClient();
  const me = useMember();
  const { token: sessionToken, lost } = useNotificationSession();
  const query = cartQuery(me?.id ?? 0, sessionToken);
  // 시청 화면에는 장바구니 개수를 읽는 상단 바가 없다.
  useQuery({ ...query, enabled: me?.role === "BUYER" && !lost });
  const { mutate } = useCartChange();
  /** 마지막으로 온 답. 다시 담는 동안에도 남겨, 띠가 사라졌다 나오며 보던 것이 움직이지 않게 한다. */
  const [result, setResult] = useState<{
    name: string;
    /** 담은 뒤의 수량. 이미 담겨 있었으면 전의 수량 그대로다. */
    quantity?: number;
    existing?: boolean;
    photo?: string;
    error?: ApiError;
  }>();

  useEffect(() => {
    if (result?.photo) cartFlight(result.photo);
  }, [result]);

  return {
    /** onAdded는 담겼을 때 부른다. 그사이 화면을 떠났거나 또 눌렀으면 부르지 않는다. */
    add: (
      item: Omit<CartAdd, "quantity">,
      name: string,
      onAdded?: () => void,
    ) => {
      let existing = false;
      mutate(
        {
          send: (token) => {
            const old = lost ? undefined : client.getQueryData(query.queryKey);
            existing = !!old?.items.some((i) => i.optionId === item.optionId);
            return addToCart({ ...item, quantity: 1 }, token);
          },
        },
        {
          onSuccess: ({ items }) => {
            const added = items.find(
              ({ optionId }) => optionId === item.optionId,
            );
            setResult({
              name,
              quantity: added?.quantity,
              existing: existing || (added?.quantity ?? 0) > 1,
              photo:
                !onAdded && !existing && added?.quantity === 1
                  ? added.imageUrl
                  : undefined,
            });
            onAdded?.();
          },
          onError: (error) => setResult({ name, error }),
        },
      );
    },
    ...result,
  };
}
