import { ListLoading } from "../ui/Loading";
import { ConfirmButton } from "../ui/ConfirmButton";
import { useLayoutEffect, useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router";
import { type CartItem, canOrder } from "../api/cart";
import { BuyerOnly } from "../auth/BuyerOnly";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { CartGroup } from "../cart/CartGroup";
import { CartOrderBar } from "../cart/CartOrderBar";
import { keepCheckout } from "../cart/checkout";
import { keptSent } from "../cart/sentOrder";
import { useCart } from "../cart/useCart";
import { useCartEdit } from "../cart/useCartEdit";
import { useCartOrder } from "../cart/useCartOrder";
import { PayDeadline } from "../payment/PayDeadline";
import { Bar } from "../ui/Bar";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";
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
  const buyerId = useMember()!.id;
  const mine = useCart(buyerId);
  // 숨길 때는 아래를 통째로 치운다. 남겨 두면 보이지 않는 띠로 주문의 답을 알리고, 알렸으니 잊는다.
  if (mine.lost === "FORBIDDEN") {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        로그인한 계정이 바뀌었어요.
      </Notice>
    );
  }
  if (mine.lost) {
    return (
      <Notice action={<LoginLink />}>
        {keptSent(buyerId)
          ? "로그인이 풀려서 주문됐는지 확인하지 못했어요."
          : "다시 로그인해 주세요."}
      </Notice>
    );
  }
  return <Items {...mine} />;
}

function Items({ cart, error, refetch }: ReturnType<typeof useCart>) {
  const { news, setNews, changeQuantity, remove, clearUnavailable, clearing } =
    useCartEdit();
  /** 상품 화면에서 '구매'를 눌러 왔으면 그 상품을 맨 위에 두고 그것만 고른 채로 시작한다. */
  const only: unknown = useLocation().state?.only;
  const [chosen, setChosen] = useState(new Map<number, boolean>());
  const buyerId = useMember()!.id;
  const navigate = useNavigate();
  const order = useCartOrder(setNews);
  const { changed, tooSoon } = useDoublePress();
  // 처음 보일 때, 빼거나 사서 아래 것이 올라올 때, 가격이나 묶음이 바뀔 때, 품절이던 것이 다시 생겨 낼 돈에 더해질 때 버튼이
  // 바뀐다.
  const shown = cart?.items
    .map((item) => [
      item.optionId,
      item.price,
      item.broadcast?.id,
      canOrder(item),
    ])
    .join();
  // 거절되면 재고도 달라진다. 주문의 답이 온 때도 센다.
  const { sending } = order;
  useLayoutEffect(changed, [changed, shown, sending]);

  /** 손님이 아는 수량. 여기서 고친 것은 바로 살 수 있고, 다른 탭에서 바뀌어 온 것은 읽을 틈을 준다. */
  const known = useRef(new Map<number, number>());
  useLayoutEffect(() => {
    for (const { optionId, quantity } of cart?.items ?? []) {
      if (known.current.get(optionId) === quantity) continue;
      known.current.set(optionId, quantity);
      changed();
    }
  }, [changed, cart]);

  if (!cart) {
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <ListLoading label="장바구니" />;
  }
  // 떠났다 돌아오면 무엇을 골랐는지 잊는다. 답을 모르는 동안에는 보낸 것을 고른 것으로 보인다.
  const isChosen = (item: CartItem) =>
    order.isAsked(item.optionId) ??
    (canOrder(item) &&
      (chosen.get(item.optionId) ??
        (typeof only !== "number" || only === item.optionId)));

  const buying = cart.items.filter(isChosen);
  // 주문됐는지 모를 때 다른 것을 바꾸면 '다시 시도하기'가 사라져, 샀는지 모른 채 지나간다.
  const locked = sending || order.isUnsure || clearing;
  const unavailable = cart.items.filter((item) => item.stock === 0);
  const buy = () => {
    if (tooSoon()) return;
    keepCheckout({
      buyerId,
      items: buying.map(({ optionId, quantity, price }) => ({
        optionId,
        quantity,
        price,
      })),
    });
    navigate("/checkout");
  };
  const removeOne = (item: CartItem) => {
    // 뺀 자리로 다음 상품이 올라온다. 막지 않으면 두 번 누를 때 그것까지 빠진다.
    if (!tooSoon()) remove(item);
  };

  const groups = byBroadcast(cart.items, only);
  const bar = news && (
    <Bar key={news.text} action={news.action} takeFocus>
      {news.text}
    </Bar>
  );
  return (
    <div className="max-w-180">
      {order.payUntil && <PayDeadline until={order.payUntil} />}
      {groups.length === 0 ? (
        <>
          <Notice action={<LinkButton to="/">첫 화면으로</LinkButton>}>
            장바구니가 비어 있어요.
          </Notice>
          {bar}
        </>
      ) : (
        <>
          {unavailable.length > 0 && (
            <div className="flex justify-end">
              <ConfirmButton
                key={unavailable
                  .map((x) => x.optionId + "-" + x.quantity)
                  .join(",")}
                tone="plain"
                isBusy={locked}
                busyLabel={clearing ? "정리하는 중" : "품절 상품 정리"}
                title="품절 상품을 뺄까요?"
                about={`품절된 상품 ${unavailable.length}가지를 장바구니에서 빼요. 한 번에 되돌릴 수 없어요.`}
                cancel="그대로 두기"
                confirm="품절 상품 빼기"
                confirmTone="danger"
                onConfirm={() => {
                  if (!locked) void clearUnavailable(unavailable);
                }}
              >
                품절 상품 {unavailable.length}가지 빼기
              </ConfirmButton>
            </div>
          )}
          <div className="divide-y divide-gray-200">
            {groups.map((items) => (
              <CartGroup
                key={items[0].broadcast?.id ?? "none"}
                broadcast={items[0].broadcast}
                otherwise={groups.length > 1 ? "그 밖의 상품" : "담은 상품"}
                items={items}
                isChosen={isChosen}
                locked={locked}
                onChoose={({ optionId }, next) =>
                  setChosen(new Map(chosen).set(optionId, next))
                }
                onChange={(item, quantity) => {
                  known.current.set(item.optionId, quantity);
                  changeQuantity(item, quantity);
                }}
                onRemove={removeOne}
              />
            ))}
          </div>
          <CartOrderBar
            items={cart.items}
            buying={buying}
            sending={sending}
            locked={locked}
            onOrder={buy}
          >
            {bar}
          </CartOrderBar>
        </>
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
