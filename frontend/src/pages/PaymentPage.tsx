import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useSearchParams } from "react-router";
import { ApiError } from "../api/client";
import type { Order } from "../api/orders";
import { isPaymentId } from "../api/payments";
import { BuyerOnly } from "../auth/BuyerOnly";
import { useMember } from "../auth/member";
import { dropCheckout } from "../cart/checkout";
import { dropSent } from "../cart/sentOrder";
import { forgetAttempt } from "../order/attempts";
import { dropOpened, markReturned, openedPayment } from "../payment/opened";
import { confirmUntilKnown, release, UNPAID, whyClosed } from "../payment/pay";
import { won } from "../ui/format";
import { LinkButton, Notice, PageTitle } from "../ui/parts";

/** 휴대폰에서 토스 화면에 갔다가 돌아오는 곳(R-815). 승인을 마치고, 결제하러 떠난 화면으로 돌려보낸다. */
export function PaymentPage() {
  return (
    <>
      <PageTitle>결제</PageTitle>
      <BuyerOnly>
        <Result />
      </BuyerOnly>
    </>
  );
}

function Result() {
  const buyerId = useMember()!.id;
  const [params] = useSearchParams();
  // 새로 고쳐도 같은 답이 나오게 주소의 값만으로 승인을 부탁한다.
  const paymentKey = params.get("paymentKey");
  const amount = Number(params.get("amount"));
  const written = params.get("orderId");
  // 떠난 화면은 이 탭이 기억하는 것이다. 주소에 다른 결제가 적혀 있으면, 결제하던 것은 그대로 둔다.
  const [opened] = useState(() => {
    const saved = openedPayment();
    return written === null || written === saved?.id ? saved : undefined;
  });
  const id = written ?? opened?.id;
  /** 토스가 돌려보낸 주소가 아니다. 아무것도 보내지 않는다. */
  const isForged =
    !!id &&
    (!isPaymentId(id) ||
      (paymentKey !== null && !(Number.isInteger(amount) && amount > 0)));
  const isAsking = !!id && !isForged;

  // 바꾸는 요청이지만 같은 것을 다시 보내도 한 번만 결제된다. 화면이 두 번 그려져도 한 번만 묻게 useQuery에 맡긴다.
  const { data, error, isFetching, refetch } = useQuery<Order, Error>({
    queryKey: ["payment", buyerId, id, paymentKey],
    enabled: isAsking,
    queryFn: async () => {
      if (!paymentKey) {
        await release(buyerId, id!);
        throw whyClosed({ code: params.get("code") });
      }
      return confirmUntilKnown(buyerId, id!, { paymentKey, amount });
    },
    retry: false,
    staleTime: Infinity,
    gcTime: Infinity,
  });

  const code = error instanceof ApiError ? error.code : "";
  const unpaid = UNPAID.includes(code);
  /** 다른 창에서 이미 결제해 그만둘 수 없었다. */
  const paidElsewhere = code === "INVALID_STATE";
  const isPaid = !!data || paidElsewhere;
  const known = isPaid || unpaid;
  useEffect(() => {
    // 돌아왔으니 떠난 화면이 결제를 그만둔 것으로 보지 않게 한다.
    if (isAsking && opened) markReturned(opened);
  }, [isAsking, opened]);
  useEffect(() => {
    if (!known || !opened) return;
    // 결과를 알았으니 떠난 화면이 다시 묻지 않게 한다.
    dropOpened();
    forgetAttempt(opened.requestId);
    dropSent(opened);
    // 산 것은 장바구니에 없다. 주문서를 남기면 빈 주문서로 돌아간다.
    if (isPaid && opened.from === "/checkout") dropCheckout();
  }, [known, isPaid, opened]);

  // 결제를 마쳤으면 주문서에는 볼 것이 없어 장바구니로 보낸다.
  const toCart = isPaid && opened?.from === "/checkout";
  const back = (
    <LinkButton
      to={toCart ? "/cart" : (opened?.from ?? "/")}
      tone={isPaid ? "plain" : "primary"}
    >
      {toCart ? "장바구니로" : opened ? "보던 화면으로" : "첫 화면으로"}
    </LinkButton>
  );
  if (!id) return <Notice action={back}>결제할 것이 없어요.</Notice>;
  if (isForged) {
    return <Notice action={back}>주소가 잘못돼 결제하지 않았어요.</Notice>;
  }
  if (isPaid) {
    return (
      <Notice
        action={
          <div className="flex flex-wrap justify-center gap-2">
            {back}
            <LinkButton to="/orders" tone="primary">
              내 주문 보기
            </LinkButton>
          </div>
        }
      >
        {data
          ? `${won(data.totalAmount)} 결제했어요.`
          : "다른 창에서 이미 결제한 주문이에요."}
      </Notice>
    );
  }
  if (isFetching) return <Notice>결제를 확인하는 중이에요.</Notice>;
  if (unpaid) {
    return <Notice action={back}>결제하지 않았어요. {error?.message}</Notice>;
  }
  // 다른 계정으로 로그인했다. 다시 불러와도 같다.
  if (code === "NOT_FOUND") {
    return <Notice action={back}>이 계정에서 확인할 수 없는 결제예요.</Notice>;
  }
  return (
    <Notice onRetry={() => void refetch()} action={back}>
      결제됐는지 확인하지 못했어요. 다시 불러와도 결제는 한 번만 돼요.
    </Notice>
  );
}
