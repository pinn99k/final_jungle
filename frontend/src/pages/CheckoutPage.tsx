import { useLayoutEffect, useState } from "react";
import {
  AddressText,
  DeliveryLoading,
  DeliveryPicker,
} from "../address/DeliveryPicker";
import { useAddresses } from "../address/useAddresses";
import { deliveryOf, useChoice } from "../address/useChoice";
import type { Address, Delivery } from "../api/addresses";
import { type CartItem, canOrder } from "../api/cart";
import { BuyerOnly } from "../auth/BuyerOnly";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { dropCheckout, keepCheckout, keptCheckout } from "../cart/checkout";
import { keptSent } from "../cart/sentOrder";
import { useCart } from "../cart/useCart";
import type { News } from "../cart/useCartEdit";
import { useCartOrder } from "../cart/useCartOrder";
import { PayDeadline } from "../payment/PayDeadline";
import { payGuide } from "../payment/payGuide";
import { withOption } from "../products/optionChoice";
import { productName } from "../products/productCopy";
import { Bar } from "../ui/Bar";
import { won } from "../ui/format";
import { ListLoading } from "../ui/Loading";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";
import { useDoublePress } from "../ui/useDoublePress";

/** 한 번에 주문할 수 있는 가짓수. 장바구니와 같다. */
const MAX_KINDS = 20;

/** 장바구니에서 고른 것의 받는 곳을 정하고 결제한다(R-803, R-818). */
export function CheckoutPage() {
  return (
    <>
      <PageTitle>주문서</PageTitle>
      <BuyerOnly>
        <Checkout />
      </BuyerOnly>
    </>
  );
}

function Checkout() {
  const buyerId = useMember()!.id;
  const mine = useCart(buyerId);
  const delivery = useAddresses(buyerId);
  const lost = mine.lost ?? delivery.lost;
  // 숨길 때는 아래를 통째로 치운다. 남겨 두면 보이지 않는 띠로 주문의 답을 알리고, 알렸으니 잊는다.
  if (lost === "FORBIDDEN") {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        로그인한 계정이 바뀌었어요.
      </Notice>
    );
  }
  if (lost) {
    return (
      <Notice action={<LoginLink />}>
        {keptSent(buyerId)
          ? "로그인이 풀려서 주문됐는지 확인하지 못했어요."
          : "다시 로그인해 주세요."}
      </Notice>
    );
  }
  return <Order buyerId={buyerId} mine={mine} delivery={delivery} />;
}

function Order({
  buyerId,
  mine: { cart, error, refetch },
  delivery,
}: {
  buyerId: number;
  mine: ReturnType<typeof useCart>;
  delivery: ReturnType<typeof useAddresses>;
}) {
  const [news, setNews] = useState<News>();
  const order = useCartOrder(setNews);
  const [checkout, setCheckout] = useState(() => keptCheckout(buyerId));
  const [form, setForm] = useState<"add" | Address>();
  const choose = ({ addressId, version }: Delivery) => {
    const next = {
      buyerId,
      items: [],
      ...checkout,
      addressId,
      addressVersion: version,
    };
    keepCheckout(next);
    setCheckout(next);
  };
  const { selected, isGone, isChanged } = useChoice(
    delivery.addresses,
    checkout?.addressId === undefined
      ? undefined
      : { addressId: checkout.addressId, version: checkout.addressVersion },
    choose,
  );
  const { changed, tooSoon } = useDoublePress();

  const { paid, sending, isUnsure } = order;
  useLayoutEffect(() => {
    if (paid) dropCheckout();
  }, [paid]);

  /** 답을 알 때까지는 보낸 것을 보이고, 받는 곳과 상품을 바꾸지 않는다. */
  const pending = sending || isUnsure;
  const sentItems = pending ? order.sentItems : undefined;
  // 답을 모르는 동안에는 지금 장바구니가 아니라 보낸 수량과 가격으로 보인다. 장바구니에서는 이름과 사진만 가져온다.
  const items: CartItem[] = !cart
    ? []
    : sentItems
      ? cart.items.flatMap((item) => {
          const sent = sentItems.find((s) => s.optionId === item.optionId);
          if (!sent) return [];
          const { quantity, unitPrice: price, broadcastId } = sent;
          // 다른 탭에서 다시 담아 방송이 바뀌었으면 그 진행자는 보낸 주문의 것이 아니다.
          const broadcast =
            item.broadcast?.id === broadcastId ? item.broadcast : null;
          return [{ ...item, quantity, price, broadcast }];
        })
      : cart.items.filter((item) =>
          checkout?.items.some(({ optionId }) => optionId === item.optionId),
        );
  /** 보냈지만 장바구니에서 빠져 이름과 사진을 모르는 것. */
  const unnamed = (sentItems ?? []).filter(
    ({ optionId }) => !items.some((item) => item.optionId === optionId),
  );

  // 눈앞에서 상품, 가격, 받는 곳이 바뀌면 이어 누른 것을 막는다.
  const shown = [
    ...items.map((item) => [
      item.optionId,
      item.quantity,
      item.price,
      canOrder(item),
    ]),
    selected?.id,
    selected?.version,
  ].join();
  useLayoutEffect(changed, [changed, shown, sending]);

  if (!cart) {
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <ListLoading label="주문서" />;
  }
  const bar = news && (
    <Bar key={news.text} action={news.action} takeFocus>
      {news.text}
    </Bar>
  );
  if (!pending && (items.length === 0 || paid)) {
    return (
      <div className="max-w-180">
        {!paid && (
          <Notice action={<LinkButton to="/cart">장바구니로</LinkButton>}>
            {checkout?.items.length
              ? "고른 상품이 장바구니에 없어요. 다시 골라 주세요."
              : "주문할 상품을 장바구니에서 골라 주세요."}
          </Notice>
        )}
        {bar}
        {paid && (
          <div className="mt-4">
            <LinkButton to="/cart">장바구니로</LinkButton>
          </div>
        )}
      </div>
    );
  }

  const missing =
    !pending &&
    checkout!.items.some(
      ({ optionId }) => !items.some((item) => item.optionId === optionId),
    );
  const differs =
    !pending &&
    items.some((item) =>
      checkout!.items.some(
        (seen) =>
          seen.optionId === item.optionId &&
          (seen.price !== item.price || seen.quantity !== item.quantity),
      ),
    );
  const short = !pending && !items.every(canOrder);
  const unnamedTotal = unnamed.reduce(
    (sum, { unitPrice, quantity }) => sum + unitPrice * quantity,
    0,
  );
  const total = items.reduce(
    (sum, { price, quantity }) => sum + price * quantity,
    unnamedTotal,
  );
  const label = sending
    ? "주문하는 중"
    : isUnsure
      ? "앞의 주문을 먼저 확인해 주세요"
      : short
        ? "장바구니에서 수량을 확인해 주세요"
        : items.length > MAX_KINDS
          ? `한 번에 ${MAX_KINDS}가지까지 결제할 수 있어요`
          : form
            ? "받는 곳을 저장해 주세요"
            : !selected
              ? "받는 곳을 골라 주세요"
              : isChanged
                ? "바뀐 받는 곳을 확인해 주세요"
                : `${items.length}가지 ${won(total)} 결제하기`;
  const ready =
    !pending &&
    !short &&
    !form &&
    !!selected &&
    !isChanged &&
    items.length > 0 &&
    items.length <= MAX_KINDS;
  const pay = () => {
    if (tooSoon() || !selected) return;
    order.buy(items, deliveryOf(selected));
  };
  const sent = order.sentDelivery;
  const sentTo = delivery.addresses?.find(
    ({ id, version }) => id === sent?.addressId && version === sent.version,
  );

  return (
    <div className="grid max-w-180 gap-8">
      {order.payUntil && <PayDeadline until={order.payUntil} />}
      <section aria-label="주문할 상품" className="grid gap-3">
        <h2 className="text-title-16 font-bold">주문할 상품</h2>
        {(missing || differs || short) && (
          <p role="alert" className="text-body-14 break-keep text-danger">
            {missing && "장바구니에서 빠진 상품이 있어요. "}
            {differs && "장바구니에서 고를 때와 가격이나 수량이 달라졌어요. "}
            {short && "품절됐거나 남은 수량이 부족한 상품이 있어요. "}
            확인해 주세요.
          </p>
        )}
        <ul className="grid gap-4">
          {items.map((item) => (
            <Line key={item.optionId} item={item} />
          ))}
        </ul>
        {unnamed.length > 0 && (
          <p className="text-body-14 break-keep">
            장바구니에 없는 상품 {unnamed.length}가지 ·{" "}
            <b className="tabular-nums">{won(unnamedTotal)}</b>
          </p>
        )}
        {!pending && (
          <div>
            <LinkButton to="/cart">장바구니에서 바꾸기</LinkButton>
          </div>
        )}
      </section>
      {pending ? (
        <section aria-label="받는 곳" className="grid gap-2">
          <h2 className="text-title-16 font-bold">받는 곳</h2>
          {sentTo ? (
            <AddressText address={sentTo} />
          ) : (
            <p className="text-body-14 break-keep text-gray-500">
              처음 보낸 받는 곳으로 확인해요. 그 뒤에 바꾼 것은 이 주문에
              들어가지 않아요.
            </p>
          )}
        </section>
      ) : delivery.addresses ? (
        <DeliveryPicker
          memberId={buyerId}
          addresses={delivery.addresses}
          selected={selected}
          isGone={isGone}
          isChanged={isChanged}
          form={form}
          onForm={setForm}
          onChoose={choose}
        />
      ) : (
        <DeliveryLoading error={delivery.error} onRetry={delivery.refetch} />
      )}
      <div className="border-t border-gray-200 pt-4">
        <div className="mb-3 *:mt-0! empty:hidden">{bar}</div>
        <p className="flex items-center justify-between text-title-16 font-bold">
          <span>낼 돈</span>
          <b className="text-heading-24 tabular-nums">{won(total)}</b>
        </p>
        <p className="mt-2 text-body-14 break-keep text-gray-500">
          {payGuide()}
        </p>
        <Button
          disabled={!ready}
          onClick={pay}
          className="mt-3 min-h-14 w-full tabular-nums"
        >
          {label}
        </Button>
      </div>
    </div>
  );
}

/** 파는 기업과 진행자를 나눠 적는다(R-820). */
function Line({ item }: { item: CartItem }) {
  const seller = item.companyNickname;
  const host = item.broadcast?.hostNickname;
  return (
    <li className="flex items-center gap-4">
      <img
        src={item.imageUrl}
        alt=""
        className="size-20 shrink-0 rounded-xl bg-gray-50 object-contain"
      />
      <div className="min-w-0 text-body-14 wrap-anywhere">
        {seller && (
          <p className="text-caption-13 font-bold text-gray-500">
            <span className="sr-only">판매자 </span>
            {seller}
          </p>
        )}
        {host && <p className="text-caption-13 text-gray-500">진행 {host}</p>}
        <p className="font-bold">
          {withOption(productName(item.name, seller), item.optionName)}
        </p>
        <p>
          {item.quantity}개 ·{" "}
          <b className="tabular-nums">{won(item.price * item.quantity)}</b>
        </p>
      </div>
    </li>
  );
}
