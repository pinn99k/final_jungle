import { useState } from "react";
import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { readCsrfCookie } from "../api/client";
import {
  writeInquiry,
  type InquiryAccess,
  type InquiryTarget,
} from "../api/orderInquiries";
import { conversationQuery, inquiryListQuery } from "../api/queries";
import type { MyOrder } from "../api/orders";
import { useMember } from "../auth/member";
import { Button, Notice } from "../ui/parts";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { koreanTime } from "../ui/format";

const label = {
  NEW: "새 문의",
  WAITING: "답변 대기",
  ANSWERED: "답변 완료",
  CLOSED: "종료",
};
const denied = (code?: string) =>
  code === "UNAUTHORIZED" || code === "FORBIDDEN" || code === "NOT_FOUND";

export function BuyerInquiries({ order }: { order: MyOrder }) {
  const me = useMember();
  const [session] = useState(() => readCsrfCookie());
  const [open, setOpen] = useState<number>();
  if (!me || me.role !== "BUYER" || me.expiresAt) return null;
  const sellers = new Map<number, string>();
  for (const { inquirySeller: seller } of order.items)
    if (seller) sellers.set(seller.id, seller.name);
  if (!sellers.size) return null;
  return (
    <div className="grid gap-2">
      {[...sellers].map(([companyId, name]) => (
        <div key={companyId}>
          <Button
            tone="plain"
            aria-expanded={open === companyId}
            onClick={() => setOpen(open === companyId ? undefined : companyId)}
            className="max-w-full gap-2 wrap-anywhere"
          >
            <span className="truncate">{name}</span>
            <span className="shrink-0">판매자 문의</span>
          </Button>
          {open === companyId && (
            <Thread
              target={{
                memberId: me.id,
                session,
                orderId: order.id,
                companyId,
              }}
            />
          )}
        </div>
      ))}
    </div>
  );
}

export function SellerInquiries({ access }: { access: InquiryAccess }) {
  const list = useInfiniteQuery(inquiryListQuery(access));
  const [open, setOpen] = useState<number>();
  if (denied(list.error?.code))
    return <Notice>로그인한 계정을 다시 확인해 주세요.</Notice>;
  const rows = list.data?.pages.flatMap((p) => p.entries);
  return (
    <section aria-label="주문 문의" className="max-w-180">
      <div className="my-3 flex items-center justify-between gap-2">
        <h2 className="text-title-16 font-bold">주문 문의</h2>
        <Button
          tone="plain"
          disabled={list.isFetching}
          onClick={() => void list.refetch()}
        >
          목록 새로 고침
        </Button>
      </div>
      {list.isPending && <Notice>문의를 불러오는 중</Notice>}
      {list.error && (
        <Notice onRetry={() => void list.refetch()}>
          문의를 불러오지 못했어요.
        </Notice>
      )}
      {rows?.length === 0 && <Notice>아직 받은 주문 문의가 없어요.</Notice>}
      <ul className="divide-y divide-gray-200">
        {rows?.map((row) => (
          <li key={row.orderId} className="py-2">
            <button
              type="button"
              aria-expanded={open === row.orderId}
              className="flex min-h-12 w-full items-center justify-between gap-3 rounded-lg px-2 py-3 text-left hover:bg-gray-50 focus-visible:outline-brand-600"
              onClick={() =>
                setOpen(open === row.orderId ? undefined : row.orderId)
              }
            >
              <span className="min-w-0">
                <b className="block truncate text-body-15">{row.productName}</b>
                <span className="text-caption-13 text-gray-500">
                  {row.orderId}번 주문 · {koreanTime(row.updatedAt)}
                </span>
              </span>
              <span className="shrink-0 text-body-14 font-bold text-brand-600">
                {label[row.status]} {open === row.orderId ? "▴" : "▾"}
              </span>
            </button>
            {open === row.orderId && (
              <Thread
                target={{
                  ...access,
                  orderId: row.orderId,
                  companyId: access.memberId,
                }}
              />
            )}
          </li>
        ))}
      </ul>
      {list.hasNextPage && (
        <Button
          tone="plain"
          disabled={list.isFetching}
          onClick={() => void list.fetchNextPage()}
        >
          문의 더 보기
        </Button>
      )}
    </section>
  );
}

function Thread({ target }: { target: InquiryTarget }) {
  const seller = target.companyId === target.memberId;
  const client = useQueryClient();
  const query = conversationQuery(target);
  const { data, error, isFetching, refetch } = useQuery(query);
  const [text, setText] = useState("");
  const save = useMutation({
    mutationFn: () => writeInquiry(target, data!, text),
    gcTime: 0,
    networkMode: "always",
    onSuccess: async () => {
      setText("");
      await client.invalidateQueries({ queryKey: query.queryKey });
      if (seller)
        await client.invalidateQueries({
          queryKey: inquiryListQuery(target).queryKey,
        });
    },
  });
  if (denied(error?.code) || denied(save.error?.code))
    return (
      <Notice>이 문의를 볼 수 없어요. 계정과 주문을 확인해 주세요.</Notice>
    );
  if (!data)
    return error ? (
      <Notice onRetry={() => void refetch()}>
        문의 내용을 불러오지 못했어요.
      </Notice>
    ) : (
      <Notice>문의 확인 중</Notice>
    );
  const canWrite = !seller || data.status === "WAITING";
  const title = seller
    ? "답변"
    : data.status === "CLOSED"
      ? "새 문의"
      : data.status === "NEW"
        ? "문의"
        : "추가 질문";
  const busy = save.isPending || isFetching;
  return (
    <section
      className="mt-2 grid gap-4 rounded-xl bg-gray-50 p-4"
      aria-label="문의 내역"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <b className="text-body-15">{label[data.status]}</b>
        <Button
          tone="plain"
          disabled={busy}
          onClick={async () => {
            const result = await refetch();
            if (result.isSuccess) save.reset();
          }}
        >
          대화 새로 고침
        </Button>
      </div>
      {data.messages.length > 0 && (
        <ol
          className="max-h-96 space-y-4 overflow-y-auto"
          aria-label="최근 글부터"
        >
          {data.messages.toReversed().map((msg, i, all) => (
            <li key={msg.id}>
              {i > 0 && msg.inquiryId !== all[i - 1].inquiryId && (
                <p className="mb-3 border-t border-gray-300 pt-3 text-caption-13 text-gray-500">
                  이전 문의
                </p>
              )}
              <p className="text-caption-13 text-gray-500">
                <b className="text-gray-900">
                  {msg.author === "BUYER" ? "구매자" : "판매자"}
                </b>{" "}
                · {koreanTime(msg.createdAt)}
              </p>
              <p className="mt-1 text-body-15 whitespace-pre-wrap wrap-anywhere">
                {msg.body}
              </p>
            </li>
          ))}
        </ol>
      )}
      {data.status === "ANSWERED" && (
        <p className="text-body-14 text-gray-700">
          답변 후 7일 안에 추가 질문이 없으면 문의가 종료돼요.
        </p>
      )}
      {data.status === "CLOSED" && (
        <p className="text-body-14 text-gray-700">
          답변 후 7일이 지나 종료된 문의예요.
        </p>
      )}
      {error && (
        <p role="alert">대화를 불러오지 못했어요. 다시 새로 고침해 주세요.</p>
      )}
      {save.error && (
        <p role="alert" className="text-body-14 text-danger">
          {save.error.code === "INVALID_STATE"
            ? "문의 상태가 바뀌었어요. 대화를 새로 고침한 뒤 확인해 주세요."
            : "전송 결과를 확인하지 못했어요. 대화를 새로 고침해 주세요."}
        </p>
      )}
      {canWrite && (
        <form
          className="grid gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            if (!busy && !error && text.trim() && !save.error) save.mutate();
          }}
        >
          <Field
            label={title + " 내용"}
            hint="주소, 전화번호 등 개인정보는 적지 마세요."
          >
            <textarea
              className={INPUT + " py-3"}
              rows={3}
              required
              maxLength={1000}
              value={text}
              disabled={save.isPending}
              onChange={(e) => setText(e.target.value)}
            />
          </Field>
          <div className="flex items-center justify-between gap-2">
            <span className="text-caption-13 text-gray-500">
              {text.length} / 1,000자
            </span>
            <Button
              type="submit"
              disabled={busy || !!error || !text.trim() || !!save.error}
            >
              {save.isPending ? "보내는 중" : title + " 보내기"}
            </Button>
          </div>
        </form>
      )}
    </section>
  );
}
