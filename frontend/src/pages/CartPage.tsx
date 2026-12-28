import { useQueryClient } from "@tanstack/react-query";
import { useLayoutEffect, useState } from "react";
import { useLocation } from "react-router";
import { type CartItem, canOrder } from "../api/cart";
import { cartQuery } from "../api/queries";
import { BuyerOnly } from "../auth/BuyerOnly";
import { CartGroup } from "../cart/CartGroup";
import { useCart } from "../cart/useCart";
import { useCartEdit } from "../cart/useCartEdit";
import { useCartOrder } from "../cart/useCartOrder";
import { Bar } from "../ui/Bar";
import { LinkButton, Notice, PageTitle } from "../ui/parts";
import { useDoublePress } from "../ui/useDoublePress";

/** 담은 것을 고치고, 고른 것만 주문한다(R-812). */
export function CartPage() {
  return (
    <>
      <PageTitle>장바구니</PageTitle>
      <BuyerOnly>
        <Cart />
      </BuyerOnly>
    </>
  );
}

function Cart() {
  const { data: cart, error, refetch } = useCart();
  const { news, setNews, changeQuantity, remove } = useCartEdit();
  /** 상품 화면에서 '구매'를 눌러 왔으면 그 상품을 맨 위에 두고 그것만 고른 채로 시작한다. */
  const only: unknown = useLocation().state?.only;
  const [chosen, setChosen] = useState(new Map<number, boolean>());
  const client = useQueryClient();
  const order = useCartOrder(setNews, (pressed) => {
    // 방송이 끝나면 '그 밖의 상품'과 한 묶음이 된다. 누르지 않은 것까지 다시 누를 때 딸려 사지지 않게 한다.
    const now = client.getQueryData(cartQuery.queryKey)?.items ?? [];
    const next = new Map(chosen);
    for (const { optionId, broadcast } of now)
      if (!broadcast)
        next.set(
          optionId,
          pressed.some((item) => item.optionId === optionId),
        );
    setChosen(next);
  });
  const { changed, tooSoon } = useDoublePress();
  // 처음 보일 때, 빼거나 사서 아래 것이 올라올 때, 가격이나 묶음이 바뀔 때 버튼이 바뀐다. 수량은 스스로 바꾼 것이라 뺀다.
  const shown = cart?.items
    .map(({ optionId, price, broadcast }) => [optionId, price, broadcast?.id])
    .join();
  // 거절되면 재고나 다른 창에서 바꾼 수량도 달라진다. 주문의 답이 온 때도 센다.
  const { sending } = order;
  useLayoutEffect(changed, [changed, shown, sending]);

  if (!cart) {
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  const isChosen = (item: CartItem) =>
    canOrder(item) &&
    (chosen.get(item.optionId) ??
      (typeof only !== "number" || only === item.optionId));

  const buy = (items: CartItem[]) => {
    if (!tooSoon()) order.buy(items);
  };
  const removeOne = (item: CartItem) => {
    // 뺀 자리로 다음 상품이 올라온다. 막지 않으면 두 번 누를 때 그것까지 빠진다.
    if (!tooSoon()) remove(item);
  };

  const groups = byBroadcast(cart.items, only);
  return (
    <div className="max-w-180">
      {groups.length === 0 ? (
        <Notice action={<LinkButton to="/">첫 화면으로</LinkButton>}>
          장바구니가 비어 있어요.
        </Notice>
      ) : (
        <>
          <div className="divide-y divide-gray-200">
            {groups.map((items, index) => (
              <CartGroup
                key={items[0].broadcast?.id ?? "none"}
                broadcast={items[0].broadcast}
                otherwise={groups.length > 1 ? "그 밖의 상품" : "담은 상품"}
                items={items}
                isChosen={isChosen}
                sending={sending}
                // 주문됐는지 모를 때 다른 것을 바꾸면 '다시 시도하기'가 사라져, 샀는지 모른 채 지나간다.
                locked={sending || order.isUnknown}
                isFirst={index === 0}
                onChoose={({ optionId }, next) =>
                  setChosen(new Map(chosen).set(optionId, next))
                }
                onChange={changeQuantity}
                onRemove={removeOne}
                onOrder={buy}
              />
            ))}
          </div>
          <p className="text-body-14 break-keep text-gray-500">
            {groups.length > 1 && "방송마다 따로 주문해요. "}
            누르면 바로 주문되고, 산 뒤에도 내 주문에서 취소할 수 있어요.
          </p>
        </>
      )}
      {news && (
        <Bar key={news.text} action={news.action} takeFocus>
          {news.text}
        </Bar>
      )}
    </div>
  );
}

/** 담은 방송마다 묶는다. first가 든 묶음과 그 상품이 맨 위로 온다. */
function byBroadcast(items: CartItem[], first: unknown) {
  const groups = new Map<number | undefined, CartItem[]>();
  const isFirst = ({ optionId }: CartItem) => Number(optionId === first);
  for (const item of items.toSorted((a, b) => isFirst(b) - isFirst(a))) {
    const id = item.broadcast?.id;
    groups.set(id, [...(groups.get(id) ?? []), item]);
  }
  return [...groups.values()];
}
