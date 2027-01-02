import {
  useInfiniteQuery,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { readCsrfCookie } from "../api/client";
import { sellerOrdersQuery } from "../api/queries";
import {
  updateShipment,
  type SellerOrder,
  type SellerStatus,
  type Parcel,
} from "../api/sellerOrders";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { watchSessionChange } from "../auth/sessionSync";
import { SellerInquiries } from "../order/OrderInquiries";
import { SellerOrderRow } from "../order/SellerOrderRow";
import { Button, FOCUS, Notice, PageTitle } from "../ui/parts";

const tabs = [
  ["NEW", "새 주문"],
  ["PREPARING", "보낼 것"],
  ["SHIPPED", "보낸 것"],
  ["CANCELED", "취소"],
  ["INQUIRIES", "문의"],
] as const;

export function SellerOrdersPage() {
  const member = useMember();
  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (!member)
    return <Notice action={<LoginLink />}>로그인해야 볼 수 있어요.</Notice>;
  if (member.role !== "COMPANY")
    return <Notice>기업 계정으로만 주문함을 볼 수 있어요.</Notice>;
  return <Inbox key={member.id} companyId={member.id} />;
}

function Inbox({ companyId }: { companyId: number }) {
  const [status, setStatus] = useState<SellerStatus>("NEW");
  const [inquiries, setInquiries] = useState(false);
  const [session] = useState(() => readCsrfCookie());
  const [changed, setChanged] = useState(false);
  const [message, setMessage] = useState("");
  const client = useQueryClient();
  useEffect(
    () =>
      watchSessionChange(() => {
        setChanged(true);
        const queryKey = ["sellerOrders", companyId];
        void client.cancelQueries({ queryKey });
        client.removeQueries({ queryKey });
      }),
    [client, companyId],
  );

  const list = useInfiniteQuery({
    ...sellerOrdersQuery(companyId, session, status),
    enabled: !changed && !inquiries,
  });
  const save = useMutation({
    mutationFn: ({ order, parcel }: { order: SellerOrder; parcel?: Parcel }) =>
      updateShipment(companyId, order, parcel),
    networkMode: "always",
    gcTime: 0,
    onSuccess: (updated) => {
      setMessage(
        updated.id +
          "번 주문을 " +
          (updated.status === "SHIPPED" ? "보낸 것" : "보낼 것") +
          "에서 확인하세요.",
      );
    },
    onSettled: () =>
      client.invalidateQueries({ queryKey: ["sellerOrders", companyId] }),
  });

  const errors = [list.error, save.error];
  if (errors.some((e) => e?.code === "UNAUTHORIZED"))
    return <Notice action={<LoginLink />}>다시 로그인해 주세요.</Notice>;
  if (changed || errors.some((e) => e?.code === "FORBIDDEN")) {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        로그인한 계정이 바뀌었어요.
      </Notice>
    );
  }
  const selected = inquiries ? "INQUIRIES" : status;
  const orders = list.data?.pages.flatMap((page) => page.orders);
  return (
    <div className="mx-auto max-w-5xl">
      <PageTitle
        action={
          !inquiries && (
            <Button
              tone="plain"
              disabled={list.isFetching || save.isPending}
              onClick={() => void list.refetch()}
            >
              새로 고침
            </Button>
          )
        }
      >
        주문함
      </PageTitle>
      <div
        className="flex justify-between gap-1 border-b border-gray-200 sm:justify-start sm:gap-8"
        role="group"
        aria-label="주문 상태"
      >
        {tabs.map(([value, label]) => (
          <button
            key={value}
            aria-pressed={selected === value}
            disabled={save.isPending}
            onClick={() => {
              setInquiries(value === "INQUIRIES");
              if (value !== "INQUIRIES") setStatus(value);
              setMessage("");
              save.reset();
            }}
            className={
              FOCUS +
              " min-h-12 min-w-11 border-b-2 text-body-15 font-bold " +
              (selected === value
                ? "border-brand-600 text-brand-600"
                : "border-transparent text-gray-500 hover:text-gray-900")
            }
          >
            {label}
          </button>
        ))}
      </div>
      {inquiries ? (
        <SellerInquiries access={{ memberId: companyId, session }} />
      ) : (
        <>
          {message && (
            <p
              role="status"
              className="mt-4 text-body-14 font-bold text-success"
            >
              {message}
            </p>
          )}
          {save.error && (
            <p
              role="alert"
              className="mt-4 text-body-14 break-keep text-danger"
            >
              {save.error.code === "INVALID_STATE"
                ? "주문이 바뀌었어요. 남은 수량과 배송 상태를 다시 확인해 주세요."
                : save.error.code === "VALIDATION_ERROR"
                  ? "택배사와 송장 번호를 확인해 주세요."
                  : "처리 결과를 확인하지 못했어요. 새로 고친 뒤 다시 시도해 주세요."}
            </p>
          )}
          {list.isPending && <Notice>주문을 불러오는 중</Notice>}
          {orders?.length === 0 && <Notice>이 상태의 주문이 없어요.</Notice>}
          {orders?.map((order) => (
            <SellerOrderRow
              key={order.id}
              order={order}
              disabled={save.isPending || !!list.error}
              pending={save.isPending && save.variables.order.id === order.id}
              onSave={(parcel) => {
                setMessage("");
                save.mutate({ order, parcel });
              }}
            />
          ))}
          {list.error && (
            <Notice onRetry={() => void list.refetch()}>
              주문을 불러오지 못했어요.
            </Notice>
          )}
          {list.hasNextPage && (
            <div className="mt-6 flex justify-center">
              <Button
                tone="plain"
                disabled={list.isFetching}
                onClick={() => void list.fetchNextPage()}
              >
                {list.isFetchingNextPage ? "불러오는 중" : "주문 더 보기"}
              </Button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
