import type { Broadcast, BroadcastProduct } from "./broadcasts";

/** 방송에 딸린 상품. 남은 수량이 정해져 있으면 한정 딜이다. */
export type Offer = { broadcast: Broadcast; product: BroadcastProduct };

export const isDeal = ({ product }: Offer) => product.remaining !== null;

export const offerKey = ({ broadcast, product }: Offer) =>
  `${broadcast.id}-${product.id}`;

const allOffers = (broadcasts: Broadcast[]) =>
  broadcasts.flatMap((broadcast) =>
    broadcast.products.map((product): Offer => ({ broadcast, product })),
  );

/** 우리 상품으로 만든 딜 */
export const companyDeals = (broadcasts: Broadcast[], company: string) =>
  allOffers(broadcasts).filter(
    (offer) => offer.product.brand === company && isDeal(offer),
  );

/** 딜을 만들 수 있는 우리 상품. 방송이 시작하기 전이고 아직 딜이 없어야 한다. */
export const dealCandidates = (broadcasts: Broadcast[], company: string) =>
  allOffers(broadcasts).filter(
    (offer) =>
      offer.product.brand === company &&
      offer.broadcast.status === "SCHEDULED" &&
      !isDeal(offer),
  );

/** 지금 이 상품을 파는 방송. 남아 있는 한정 딜을 먼저 고른다. */
export function liveOffer(broadcasts: Broadcast[], productId: number) {
  const offers = allOffers(broadcasts).filter(
    ({ broadcast, product }) =>
      broadcast.status === "LIVE" && product.id === productId,
  );
  return (
    offers.find(({ product }) => product.remaining) ??
    offers.find(isDeal) ??
    offers.at(0)
  );
}

/** 지금 방송에서 파는 상품. 여러 방송이 같은 상품을 팔아도 상세에 나오는 것 하나만 남긴다. */
export function liveProducts(broadcasts: Broadcast[]) {
  const ids = new Set(allOffers(broadcasts).map(({ product }) => product.id));
  return [...ids].flatMap((id) => liveOffer(broadcasts, id)?.product ?? []);
}
