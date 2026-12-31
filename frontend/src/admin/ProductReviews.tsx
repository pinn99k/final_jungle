import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { decideProduct, type PendingProduct } from "../api/products";
import {
  pendingProductsQuery,
  PRODUCTS_KEY,
  PRODUCT_REVIEWS_KEY,
  noticeLost,
} from "../api/queries";
import { type ApiError } from "../api/client";
import { FactTable } from "../products/FactTable";
import { optionName } from "../products/optionChoice";
import { toKoreanInput, won } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, FOCUS, Notice } from "../ui/parts";

const cause = {
  ANIMAL: "살아있는 동물 거래 의심",
  MISMATCH: "사진과 상품 정보 불일치",
  UNCERTAIN: "판매 대상 확인 필요",
  UNAVAILABLE: "자동 검수 미완료",
};

export function ProductReviews() {
  const member = useMember();
  const { lost, token } = useNotificationSession();
  if (lost || !member)
    return (
      <Notice onRetry={() => location.reload()}>
        로그인 정보가 바뀌었어요. 새로고침해 주세요.
      </Notice>
    );
  return <Queue adminId={member.id} token={token} />;
}

function Queue({ adminId, token }: { adminId: number; token?: string }) {
  const queue = useQuery(pendingProductsQuery(adminId, token));
  const [selected, setSelected] = useState<number>();
  const [message, setMessage] = useState("");
  if (queue.error)
    return (
      <Notice onRetry={queue.refetch}>검수 목록을 불러오지 못했어요.</Notice>
    );
  if (!queue.data || !queue.isFetchedAfterMount)
    return <Notice>검수 요청을 불러오는 중이에요.</Notice>;
  return (
    <>
      <div className="mb-4 flex items-center justify-between gap-3">
        <p className="text-body-14 break-keep text-gray-500">
          먼저 접수된 순서로 최대 50건을 보여 줘요.
        </p>
        <Button
          tone="plain"
          className="shrink-0"
          disabled={queue.isFetching}
          onClick={() => void queue.refetch()}
        >
          새로고침
        </Button>
      </div>
      {message && (
        <p className="mb-3 text-body-15 font-bold" role="status">
          {message}
        </p>
      )}
      {queue.data.length === 0 ? (
        <Notice>검수를 기다리는 상품이 없어요.</Notice>
      ) : (
        <ul className="divide-y divide-gray-200 border-y border-gray-200">
          {queue.data.map((p) => (
            <li key={p.id}>
              <button
                type="button"
                aria-expanded={selected === p.id}
                onClick={() => {
                  setMessage("");
                  setSelected(selected === p.id ? undefined : p.id);
                }}
                className={`grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-3 py-4 text-left ${FOCUS}`}
              >
                <span className="grid gap-1 wrap-anywhere">
                  <strong className="text-title-16">{p.name}</strong>
                  <span className="text-body-14 text-gray-500">
                    {p.seller} ·{" "}
                    {toKoreanInput(new Date(p.createdAt)).replace("T", " ")}
                  </span>
                  <span className="text-body-14 font-semibold text-warning">
                    {cause[p.verdict]}
                  </span>
                </span>
                <span className="text-body-14 font-bold underline">
                  {selected === p.id ? "접기" : "검수하기"}
                </span>
              </button>
              {selected === p.id && (
                <Review
                  adminId={adminId}
                  product={p}
                  onDone={(notice) => {
                    setSelected(undefined);
                    setMessage(notice);
                  }}
                />
              )}
            </li>
          ))}
        </ul>
      )}
    </>
  );
}

function Review({
  adminId,
  product: p,
  onDone,
}: {
  adminId: number;
  product: PendingProduct;
  onDone: (notice: string) => void;
}) {
  const queries = useQueryClient();
  const [action, setAction] = useState<"approve" | "reject">();
  const [reason, setReason] = useState("");
  const [loaded, setLoaded] = useState<Set<number>>(new Set());
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const decision = useMutation<unknown, ApiError, string | undefined>({
    mutationFn: (note) =>
      noticeLost(queries, decideProduct(adminId, p.id, note)),
    onSuccess: (_, note) => {
      void queries.invalidateQueries({ queryKey: PRODUCTS_KEY });
      onDone(
        note === undefined
          ? "승인한 상품을 공개했어요."
          : "반려 사유를 판매자에게 전달했어요.",
      );
    },
    onError: (error) => {
      if (error.code === "INVALID_STATE")
        onDone("다른 운영자가 이미 처리한 상품이에요.");
    },
    onSettled: () =>
      queries.invalidateQueries({ queryKey: PRODUCT_REVIEWS_KEY }),
  });
  const busy = decision.isPending;
  const ready = loaded.size === p.photoCount && !failed;
  const { origin, features, notices } = p.facts;
  return (
    <div className="grid gap-5 pb-6">
      <div className="grid items-start gap-5 lg:grid-cols-2">
        <div className="grid gap-3">
          <h3 className="text-body-15 font-bold">상품 사진 {p.photoCount}장</h3>
          <div className="grid grid-cols-2 gap-2">
            {Array.from({ length: p.photoCount }, (_, i) => (
              <img
                key={i + "-" + attempt}
                src={`/api/admin/product-submissions/${p.id}/images/${i}`}
                alt={`${p.name} 사진 ${i + 1}`}
                className="aspect-square w-full rounded-lg bg-gray-100 object-contain first:col-span-2"
                onLoad={() => setLoaded((prev) => new Set(prev).add(i))}
                onError={() => setFailed(true)}
              />
            ))}
          </div>
          {failed && (
            <Notice
              onRetry={() => {
                setLoaded(new Set());
                setFailed(false);
                setAttempt((n) => n + 1);
              }}
            >
              사진을 불러오지 못해 승인할 수 없어요.
            </Notice>
          )}
        </div>
        <FactTable
          facts={[
            { label: "상품 종류", value: p.kind ?? "목록에 없음" },
            { label: "판매 가격", value: won(p.price) },
            {
              label: "옵션과 재고",
              value: p.options
                .map((o) => `${optionName(o) ?? "기본"} · ${o.stock}개`)
                .join("\n"),
            },
            { label: "설명", value: p.description ?? "없음" },
            { label: "태그", value: p.tags.join(", ") || "없음" },
            ...(origin?.value
              ? [{ label: origin.label, value: origin.value }]
              : []),
            ...features,
            ...notices,
          ]}
        />
      </div>
      {!action ? (
        <div className="flex justify-end gap-2">
          <Button tone="plain" onClick={() => setAction("reject")}>
            반려 사유 작성
          </Button>
          <Button disabled={!ready} onClick={() => setAction("approve")}>
            승인
          </Button>
        </div>
      ) : (
        <div className="grid gap-3">
          {action === "approve" ? (
            <p className="font-bold break-keep wrap-anywhere">
              승인하면 ‘{p.name}’ 상품이 바로 공개돼요.
            </p>
          ) : (
            <label className="text-body-15 font-bold">
              반려 사유
              <textarea
                className={INPUT + " py-3 font-normal"}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                maxLength={300}
                disabled={busy}
                placeholder="판매자가 고칠 부분을 알려 주세요."
              />
              <span className="text-body-14 font-normal text-gray-500">
                반려하면 사진은 삭제되고 판매자에게 사유가 보여요.
              </span>
            </label>
          )}
          {decision.error && (
            <p role="alert" className="text-danger">
              {decision.error.message}
            </p>
          )}
          <div className="flex justify-end gap-2">
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => {
                setAction(undefined);
                decision.reset();
              }}
            >
              취소
            </Button>
            {action === "approve" ? (
              <Button
                disabled={busy || !ready}
                onClick={() => decision.mutate(undefined)}
              >
                승인하고 공개
              </Button>
            ) : (
              <Button
                tone="danger"
                disabled={busy || !reason.trim()}
                onClick={() => decision.mutate(reason.trim())}
              >
                반려하기
              </Button>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
