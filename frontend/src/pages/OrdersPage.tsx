import { ListLoading } from "../ui/Loading";
import { useInfiniteQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { readCsrfCookie } from "../api/client";
import { myOrdersQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { watchSessionChange } from "../auth/sessionSync";
import { OrderCard } from "../order/OrderCard";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

export function OrdersPage() {
  return (
    <div className="mx-auto max-w-5xl">
      <PageTitle>내 주문</PageTitle>
      <Orders />
    </div>
  );
}

function Orders() {
  const member = useMember();
  if (member === undefined) return <ListLoading label="내 주문" />;
  if (!member)
    return <Notice action={<LoginLink />}>로그인해야 볼 수 있어요.</Notice>;
  if (member.role !== "BUYER")
    return <Notice>소비자 계정으로만 볼 수 있는 화면이에요.</Notice>;
  return <MyOrders buyerId={member.id} />;
}

function MyOrders({ buyerId }: { buyerId: number }) {
  const queries = useQueryClient();
  // 화면을 연 시점의 세션 토큰을 고정해 다른 탭에서 A -> B -> A로 바뀌어도 이전 조회를 거부한다.
  const [sessionToken] = useState(() => readCsrfCookie());
  const [sessionChanged, setSessionChanged] = useState(false);

  useEffect(
    () =>
      watchSessionChange(() => {
        setSessionChanged(true);
        const queryKey = ["myOrders", buyerId];
        void queries.cancelQueries({ queryKey });
        queries.removeQueries({ queryKey });
      }),
    [buyerId, queries],
  );

  const {
    data,
    error,
    refetch,
    hasNextPage,
    fetchNextPage,
    isFetching,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useInfiniteQuery({
    ...myOrdersQuery(buyerId, sessionToken),
    enabled: !sessionChanged,
  });

  // 다른 탭에서 로그인이나 로그아웃이 일어나면 진행 중인 조회와 이전 목록을 즉시 숨긴다.
  if (sessionChanged) {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        로그인한 계정이 바뀌었어요.
      </Notice>
    );
  }
  // 이어 읽는 사이에 권한을 잃었다면 앞서 받은 주문도 숨긴다.
  if (error?.code === "UNAUTHORIZED") {
    return <Notice action={<LoginLink />}>다시 로그인해 주세요.</Notice>;
  }
  if (error?.code === "FORBIDDEN") {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        {error.message}
      </Notice>
    );
  }
  const orders = data?.pages.flatMap((page) => page.orders);
  if (!orders?.length) {
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    if (!orders) return <ListLoading label="내 주문" />;
    return (
      <Notice action={<LinkButton to="/">방송 보러 가기</LinkButton>}>
        아직 주문한 상품이 없어요.
      </Notice>
    );
  }
  return (
    <>
      {error && !isFetchNextPageError && (
        <Notice onRetry={refetch}>주문을 새로 불러오지 못했어요.</Notice>
      )}
      <ul className="max-w-180 divide-y divide-gray-200 border-y border-gray-200">
        {orders.map((order) => (
          <li key={order.id}>
            <OrderCard order={order} />
          </li>
        ))}
      </ul>
      {hasNextPage && (
        <div className="mt-8 flex max-w-180 flex-col items-center gap-2">
          <Button
            tone="plain"
            onClick={() => fetchNextPage()}
            disabled={isFetching}
            className="min-w-36"
          >
            {isFetchingNextPage ? "불러오는 중" : "주문 더 보기"}
          </Button>
          {isFetchNextPageError && (
            <p role="alert" className="text-body-14 text-danger">
              주문을 더 불러오지 못했어요. 다시 눌러 주세요.
            </p>
          )}
        </div>
      )}
    </>
  );
}
