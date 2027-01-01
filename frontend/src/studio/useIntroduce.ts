import { tapFeedback } from "../ui/feedback";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import {
  type CurrentProduct,
  finishProduct,
  introduceProduct,
} from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery } from "../api/queries";

/** 소개하는 상품을 넘기고 설명을 끝낸다. 누른 때가 설명 장면이 시작하고 끝나는 곳이 된다. */
export function useIntroduce(
  id: number,
  current: CurrentProduct | null,
  introduced: Set<number>,
) {
  const queries = useQueryClient();
  const query = broadcastQuery(id);
  const { data, error: unread, refetch, isFetchedAfterMount } = useQuery(query);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  const change = (request: Promise<CurrentProduct>) => {
    setBusy(true);
    setError(undefined);
    request
      .then(
        (changed) => {
          if (changed.endedMs === null) tapFeedback();
          return queries.setQueryData(query.queryKey, (before) =>
            before && (before.current?.eventId ?? 0) < changed.eventId
              ? {
                  ...before,
                  current: changed,
                  products: before.products.map((p) =>
                    p.id === changed.productId ? { ...p, introduced: true } : p,
                  ),
                }
              : before,
          );
        },
        (failure: ApiError) => {
          setError(failure.message);
          // 소식이 끊긴 사이에 방송이 끝났을 수 있다. 다시 읽어 끝난 화면으로 바꾼다.
          if (failure.code === "INVALID_STATE") void refetch();
        },
      )
      .finally(() => setBusy(false));
  };

  // 보관해 둔 옛 값으로 '다음 상품'을 정하면 이미 소개한 상품으로 돌아갈 수 있다.
  const broadcast = isFetchedAfterMount ? data : undefined;
  const products = broadcast?.products ?? [];
  return {
    loading: !isFetchedAfterMount,
    unread: broadcast ? undefined : unread,
    refetch,
    products,
    introduced,
    current,
    introducing:
      current?.endedMs === null
        ? products.find((each) => each.id === current.productId)
        : undefined,
    // 아직 소개한 상품이 없으면 -1이라 첫 상품이 다음 상품이다.
    next: products[
      products.findIndex((each) => each.id === current?.productId) + 1
    ],
    busy,
    error,
    introduce: (productId: number) =>
      change(introduceProduct(id, productId, current?.eventId ?? 0)),
    finish: () => current && change(finishProduct(id, current.eventId)),
  };
}

export type Introduce = ReturnType<typeof useIntroduce>;
