import { useInfiniteQuery } from "@tanstack/react-query";
import { myOrdersQuery } from "../api/queries";
import { BuyerOnly } from "../auth/BuyerOnly";
import { OrderCard } from "../order/OrderCard";
import { Button, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 내가 산 것을 최근 것부터 보고 취소한다. */
export function OrdersPage() {
  return (
    <>
      <PageTitle>내 주문</PageTitle>
      <BuyerOnly>
        <MyOrders />
      </BuyerOnly>
    </>
  );
}

function MyOrders() {
  const {
    data,
    error,
    refetch,
    hasNextPage,
    fetchNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useInfiniteQuery({
    ...myOrdersQuery,
    // 방송을 보는 창에서 사고 이 창으로 돌아오면 바로 보이게 한다.
    refetchOnWindowFocus: true,
  });
  const orders = data?.pages.flatMap((page) => page.orders);

  if (!orders) {
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  if (orders.length === 0) {
    return (
      <Notice action={<LinkButton to="/">첫 화면으로</LinkButton>}>
        아직 산 상품이 없어요.
      </Notice>
    );
  }
  return (
    <>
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
            disabled={isFetchingNextPage}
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
