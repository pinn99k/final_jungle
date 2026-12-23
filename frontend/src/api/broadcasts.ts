import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "./client";
import { liveOffer } from "./deals";
import { isSample } from "./isSample";
import type { Product } from "./products";
import { sampleBroadcasts } from "./sampleShop";

export type BroadcastProduct = Product & {
  /** 한정 딜의 남은 수량. 딜이 아니면 null */
  remaining: number | null;
  /** 딜로 내놓은 수량 */
  dealQuantity?: number;
};

// 화면에 필요한 값만 적었다. API 모양을 제안하는 것이 아니다.
export type Broadcast = {
  id: number;
  title: string;
  company: string;
  host: string;
  startsAt: string;
  minutes: number;
  status: "SCHEDULED" | "LIVE" | "ENDED";
  featuredProductId: number;
  products: BroadcastProduct[];
};

type BroadcastChange = Partial<Pick<Broadcast, "status" | "featuredProductId">>;

// 방송 API(#92)를 붙일 때는 이 파일만 바꾼다. 그 전에는 예시 실행에서만 값이 있고,
// 바꾼 값은 새로고침하면 처음으로 돌아간다.
let broadcasts: Broadcast[] = isSample ? sampleBroadcasts : [];

export function useBroadcasts() {
  return useQuery({
    queryKey: ["broadcasts"],
    queryFn: () => broadcasts,
    enabled: isSample,
  });
}

export function useBroadcast(id: string) {
  return useQuery({
    queryKey: ["broadcasts", id],
    queryFn: () => {
      const broadcast = broadcasts.find((item) => String(item.id) === id);
      if (!broadcast) throw new ApiError("NOT_FOUND", "없는 방송이에요.");
      return broadcast;
    },
    enabled: isSample,
  });
}

export function useUpdateBroadcast(id: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (change: BroadcastChange) => {
      broadcasts = broadcasts.map((item) =>
        String(item.id) === id ? { ...item, ...change } : item,
      );
    },
    // 방송이 시작하거나 끝나면 상품 목록의 딜 가격도 바뀐다.
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ["broadcasts"] }),
        queryClient.invalidateQueries({ queryKey: ["products"] }),
      ]),
  });
}

type NewDeal = {
  broadcastId: number;
  productId: number;
  price: number;
  quantity: number;
};

export function useCreateDeal() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ broadcastId, productId, price, quantity }: NewDeal) =>
      changeProduct(broadcastId, productId, () => ({
        price,
        remaining: quantity,
        dealQuantity: quantity,
      })),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: ["broadcasts"] }),
  });
}

/** 예시 주문이 딜의 남은 수량을 바꾼다. 딜이 아니면 false. 서버를 붙이면 지운다. */
export function changeSampleDeal(
  broadcastId: number,
  productId: number,
  change: number,
) {
  const remaining = broadcasts
    .find(({ id }) => id === broadcastId)
    ?.products.find(({ id }) => id === productId)?.remaining;
  if (remaining == null) return false;
  changeProduct(broadcastId, productId, () => ({
    remaining: remaining + change,
  }));
  return true;
}

function changeProduct(
  broadcastId: number,
  productId: number,
  change: (product: BroadcastProduct) => Partial<BroadcastProduct>,
) {
  broadcasts = broadcasts.map((broadcast) =>
    broadcast.id === broadcastId
      ? {
          ...broadcast,
          products: broadcast.products.map((product) =>
            product.id === productId
              ? { ...product, ...change(product) }
              : product,
          ),
        }
      : broadcast,
  );
}

/** 이 시간에 확정된 다른 방송이 있는지. 끝나는 시각에 바로 시작하면 겹치지 않는다. */
export function isBusy(
  broadcasts: Broadcast[],
  host: string,
  slot: Pick<Broadcast, "startsAt" | "minutes">,
) {
  const range = ({ startsAt, minutes }: typeof slot) => {
    const start = Date.parse(startsAt);
    return { start, end: start + minutes * 60_000 };
  };
  const wanted = range(slot);
  return broadcasts.some((broadcast) => {
    const { start, end } = range(broadcast);
    return (
      broadcast.host === host &&
      broadcast.status !== "ENDED" &&
      start < wanted.end &&
      wanted.start < end
    );
  });
}

/** 선정하면 방송이 확정된다. 서버를 붙이면 서버가 하므로 지운다. */
export function addSampleBroadcast(
  broadcast: Omit<Broadcast, "id" | "status" | "featuredProductId">,
) {
  if (isBusy(broadcasts, broadcast.host, broadcast))
    throw new ApiError("CONFLICT", "이 시간에 확정된 다른 방송이 있어요.");
  const id = Math.max(...broadcasts.map((item) => item.id)) + 1;
  broadcasts = [
    ...broadcasts,
    {
      ...broadcast,
      id,
      status: "SCHEDULED",
      featuredProductId: broadcast.products[0].id,
    },
  ];
  return id;
}

/** 쇼호스트가 취소하면 그 방송은 없어진다. 서버를 붙이면 지운다. */
export function removeSampleBroadcast(id: number) {
  broadcasts = broadcasts.filter((broadcast) => broadcast.id !== id);
}

/** 지금 방송 중인 한정 딜의 가격. 서버를 붙이면 서버가 하므로 지운다. */
export function sampleDealPrice(productId: number) {
  const product = liveOffer(broadcasts, productId)?.product;
  return product && product.remaining !== null ? product.price : undefined;
}

export function featuredProduct(broadcast: Broadcast) {
  return broadcast.products.find(
    (product) => product.id === broadcast.featuredProductId,
  );
}
