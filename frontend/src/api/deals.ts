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

const companyProducts = (broadcasts: Broadcast[], company: string): Deal[] =>
  broadcasts.flatMap((broadcast) =>
    broadcast.products
      .filter(({ brand }) => brand === company)
      .map((product) => ({ broadcast, product })),
  );
