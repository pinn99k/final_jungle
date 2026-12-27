import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import {
  type CurrentProduct,
  finishProduct,
  introduceProduct,
} from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery } from "../api/queries";
import { elapsed } from "../ui/format";
import { Button, Notice } from "../ui/parts";

type Props = { id: number; live: boolean };

/** 쇼호스트가 소개할 상품을 보고 다음으로 넘기거나 설명을 끝내는 자리. 누른 때가 설명 장면이 시작하고 끝나는 곳이 된다. */
export function HostProducts({ id, live }: Props) {
  const queries = useQueryClient();
  const query = broadcastQuery(id);
  const {
    data: broadcast,
    error: unread,
    refetch,
    isFetchedAfterMount,
  } = useQuery(query);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  // 보관해 둔 옛 값으로 '다음 상품'을 정하면 이미 소개한 상품으로 돌아갈 수 있다.
  if (!isFetchedAfterMount) return <Notice>상품을 불러오는 중</Notice>;
  if (!broadcast) {
    return <Notice onRetry={refetch}>{unread?.message}</Notice>;
  }
  const { products, current } = broadcast;
  if (products.length === 0) {
    return (
      <p className="p-4 text-body-14 text-dark-muted">
        이 방송에 담은 상품이 없어요.
      </p>
    );
  }
  const introducing =
    live && current?.endedMs === null
      ? products.find(({ id }) => id === current.productId)
      : undefined;
  // 아직 소개한 상품이 없으면 -1이라 첫 상품이 다음 상품이다.
  const next =
    products[products.findIndex(({ id }) => id === current?.productId) + 1];

  const change = (request: Promise<CurrentProduct>) => {
    setBusy(true);
    setError(undefined);
    request
      .then(
        (changed) =>
          queries.setQueryData(
            query.queryKey,
            (before) => before && { ...before, current: changed },
          ),
        (failure: ApiError) => setError(failure.message),
      )
      .finally(() => setBusy(false));
  };

  return (
    <section aria-labelledby="host-products" className="p-4">
      <h2 id="host-products" className="mb-2 text-title-16 font-bold">
        소개할 상품
      </h2>
      {live ? (
        // 이름이 한 줄이든 두 줄이든 버튼이 움직이지 않게 버튼을 먼저 둔다. 움직이면 이어서 누를 때 다른 버튼이 눌린다.
        <div className="mb-3 grid gap-3 lg:grid-cols-2 lg:items-start">
          <Button
            className="w-full py-2 wrap-anywhere"
            disabled={busy || !next}
            onClick={() => next && change(introduceProduct(id, next.id))}
          >
            {next ? `다음 상품: ${next.name}` : "마지막 상품이에요"}
          </Button>
          {/* 쇼호스트는 상품을 들고 떨어져 서 있어서, 지금 무엇을 소개하는지는 멀리서도 읽혀야 한다. */}
          <p role="status">
            <span className="block text-body-14 text-brand-400">
              지금 소개 중
            </span>
            <b className="line-clamp-2 text-heading-28 break-keep wrap-anywhere">
              {introducing ? introducing.name : "없음"}
            </b>
          </p>
        </div>
      ) : (
        <p className="mb-2 text-body-14 text-dark-muted">
          방송을 켜면 상품을 넘길 수 있어요.
        </p>
      )}
      {error && (
        <p role="alert" className="mb-2 text-dark-danger">
          {error}
        </p>
      )}
      <ol className="grid gap-2">
        {products.map((product, index) => {
          const shown = product.id === current?.productId ? current : null;
          const isCurrent = shown?.endedMs === null;
          return (
            <li
              key={product.id}
              aria-current={isCurrent || undefined}
              className={`flex items-center gap-2 border bg-dark-panel p-2 ${isCurrent ? "border-dark-text" : "border-dark-line"}`}
            >
              <b className="w-6 text-center tabular-nums">{index + 1}</b>
              <img
                src={product.imageUrl}
                alt=""
                className="size-12 bg-dark-placeholder object-cover"
              />
              <span className="min-w-0 flex-1 text-body-15 wrap-anywhere">
                {product.name}
                {isCurrent && (
                  <b className="block text-body-14 text-brand-400">
                    소개 중 · {elapsed(shown.offsetMs)}부터
                  </b>
                )}
                {shown && shown.endedMs !== null && (
                  <span className="block text-body-14 text-dark-muted">
                    설명 끝 · {elapsed(shown.offsetMs)}부터{" "}
                    {elapsed(shown.endedMs)}까지
                  </span>
                )}
              </span>
              {live && isCurrent && (
                <Button
                  tone="plain"
                  className="shrink-0"
                  disabled={busy}
                  onClick={() => change(finishProduct(id))}
                >
                  설명 끝내기
                </Button>
              )}
              {live && !isCurrent && (
                <Button
                  tone="plain"
                  className="shrink-0"
                  aria-label={`${product.name} 소개하기`}
                  disabled={busy}
                  onClick={() => change(introduceProduct(id, product.id))}
                >
                  소개하기
                </Button>
              )}
            </li>
          );
        })}
      </ol>
    </section>
  );
}
