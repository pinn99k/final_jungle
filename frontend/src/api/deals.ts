import type { Broadcast, BroadcastProduct } from "./broadcasts";

/** 한정 딜은 방송에 딸린 상품에 가격과 수량을 붙인 것이다. */
export type Deal = { broadcast: Broadcast; product: BroadcastProduct };

/** 우리 상품으로 만든 딜 */
export const companyDeals = (broadcasts: Broadcast[], company: string) =>
  companyProducts(broadcasts, company).filter(
    ({ product }) => product.remaining !== null,
  );

/** 딜을 만들 수 있는 우리 상품. 방송이 시작하기 전이고 아직 딜이 없어야 한다. */
export const dealCandidates = (broadcasts: Broadcast[], company: string) =>
  companyProducts(broadcasts, company).filter(
    ({ broadcast, product }) =>
      broadcast.status === "SCHEDULED" && product.remaining === null,
  );

/** 지금 이 상품을 파는 방송. 남아 있는 한정 딜을 먼저 고른다. */
export function liveOffer(broadcasts: Broadcast[], productId: number) {
  const offers = broadcasts
    .filter(({ status }) => status === "LIVE")
    .flatMap((broadcast): Deal[] =>
      broadcast.products
        .filter(({ id }) => id === productId)
        .map((product) => ({ broadcast, product })),
    );
  return (
    offers.find(({ product }) => product.remaining) ??
    offers.find(({ product }) => product.remaining !== null) ??
    offers.at(0)
  );
}

/** 지금 방송에서 파는 상품. 여러 방송이 같은 상품을 팔아도 상세에 나오는 것 하나만 남긴다. */
export function liveProducts(broadcasts: Broadcast[]) {
  const live = broadcasts.filter(({ status }) => status === "LIVE");
  const ids = new Set(
    live.flatMap((item) => item.products.map(({ id }) => id)),
  );
  return [...ids].flatMap((id) => liveOffer(live, id)?.product ?? []);
}

const companyProducts = (broadcasts: Broadcast[], company: string): Deal[] =>
  broadcasts.flatMap((broadcast) =>
    broadcast.products
      .filter(({ brand }) => brand === company)
      .map((product) => ({ broadcast, product })),
  );
