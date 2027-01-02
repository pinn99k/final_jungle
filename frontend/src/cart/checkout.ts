/** 장바구니에서 골라 주문서로 가져온 것. 이름이나 주소는 담지 않는다. */
export type Checkout = {
  buyerId: number;
  /** 고를 때 본 수량과 가격. 주문서에서 달라졌으면 알린다. */
  items: { optionId: number; quantity: number; price: number }[];
  /** 주문서에서 고른 배송지. 아직 고르지 않았으면 없다. */
  addressId?: number;
  /** 고른 배송지에서 확인한 버전. */
  addressVersion?: number;
};

const KEY = "checkout";

/** 새로 고치거나 로그인하고 돌아와도 남게 탭의 저장소에 둔다. 저장소가 막힌 브라우저를 위해 여기에도 둔다. */
let kept: Checkout | undefined;

export function keepCheckout(next: Checkout) {
  kept = next;
  try {
    sessionStorage.setItem(KEY, JSON.stringify(next));
  } catch (error) {
    console.warn("주문서를 탭에 남기지 못했어요.", error);
  }
}

/** 이 사람이 고른 것. 다른 사람이 고른 것은 주지 않는다. */
export function keptCheckout(buyerId: number) {
  if (!kept) {
    try {
      const saved: unknown = JSON.parse(sessionStorage.getItem(KEY) ?? "null");
      if (saved && typeof saved === "object" && "items" in saved) {
        kept = saved as Checkout;
      }
    } catch (error) {
      console.warn("주문서를 읽지 못했어요.", error);
    }
  }
  return kept?.buyerId === buyerId && Array.isArray(kept.items)
    ? kept
    : undefined;
}

export function dropCheckout() {
  kept = undefined;
  try {
    sessionStorage.removeItem(KEY);
  } catch (error) {
    console.warn("주문서를 지우지 못했어요.", error);
  }
}
