import type { ReactNode } from "react";
import { useNow } from "../ui/useNow";
import type { BroadcastProduct } from "../api/broadcasts";
import { elapsed, won } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import { useDoublePress } from "../ui/useDoublePress";
import type { Introduce } from "./useIntroduce";

/** 상품 이름은 화면에서 떨어져 있어도 읽히게, 긴 이름은 목록에서 다시 볼 수 있게 한다. */
export function CurrentItem({
  product,
  error,
  empty = "소개 중인 상품이 없어요",
  label = "지금 소개 중",
}: {
  product?: BroadcastProduct;
  error?: string;
  empty?: string;
  label?: ReactNode;
}) {
  return (
    <div className="stage-current flex min-w-0 items-center gap-3">
      {product && (
        <span className="work-thumbnail size-12 shrink-0 lg:size-16">
          <img src={product.imageUrl} alt="" className="size-full" />
        </span>
      )}
      <div className="min-w-0">
        {error ? (
          <p
            role="alert"
            title={error}
            className="truncate text-caption-13 font-semibold text-danger"
          >
            {error}
          </p>
        ) : (
          product && (
            <p className="truncate text-caption-13 font-bold text-brand-600">
              {typeof label === "string" ? (
                <span className="stage-current-label">{label}</span>
              ) : (
                label
              )}
              <span className="ml-2 text-gray-500 tabular-nums">
                {won(product.price)}
              </span>
            </p>
          )
        )}
        <p
          role="status"
          title={product?.name}
          className={
            product
              ? "line-clamp-1 text-title-16 font-extrabold break-keep wrap-anywhere lg:line-clamp-2 lg:text-heading-24 xl:text-heading-28"
              : "truncate text-title-16 font-bold"
          }
        >
          {product?.name ?? empty}
        </p>
      </div>
    </div>
  );
}

function ProductTime({
  startedAt,
  offsetMs,
}: {
  startedAt: string;
  offsetMs: number;
}) {
  const now = useNow();
  const since = Date.parse(startedAt) + offsetMs;
  return (
    <span
      role="timer"
      aria-label="상품 설명 시간"
      className="font-mono"
      title={elapsed(offsetMs) + "부터 소개 중"}
    >
      {elapsed(Math.max(0, now - since))}
    </span>
  );
}

/** 다음 상품 버튼의 자리는 이름이 길어지거나 실적이 바뀌어도 움직이지 않는다. */
export function NextProduct({
  products,
  startedAt,
}: {
  products: Introduce;
  startedAt: string | null;
}) {
  const { introducing, next, busy, error, introduce } = products;
  let empty = "소개 중인 상품이 없어요";
  if (products.loading) empty = "상품을 불러오는 중";
  else if (products.unread) empty = "상품을 불러오지 못했어요";
  else if (!products.products.length) empty = "담은 상품이 없어요";

  const { changed, tooSoon } = useDoublePress();
  const last = !next && introducing;
  const first = products.products[0];
  const upcoming = last ? undefined : (next ?? first);
  const position =
    products.products.findIndex((p) => p.id === introducing?.id) + 1;
  const finish = () => {
    if (tooSoon()) return;
    changed();
    products.finish();
  };
  let action = "다음 상품";
  if (busy) action = "상품 변경 중";
  else if (next && !products.current) action = "첫 상품 소개";
  else if (last) action = "설명 끝내기";
  else if (!first) action = "소개할 상품 없음";
  else if (!next)
    action = products.introduced.has(first.id)
      ? "첫 상품 다시 소개"
      : "첫 상품 소개";
  return (
    <div className="stage-next grid h-full w-full min-w-0 grid-cols-1 items-center gap-1 max-lg:grid-rows-[2.75rem_1fr] lg:grid-cols-[minmax(0,1fr)_minmax(0,min(38%,20rem))] lg:gap-5">
      <Button
        className="w-full min-w-0 gap-2 px-3! lg:col-start-2 lg:row-start-1 lg:min-h-14"
        title={upcoming?.name}
        disabled={busy || !first}
        tone={last ? "plain" : "primary"}
        onClick={() => {
          // 설명을 끝낸 직후 같은 자리에 나타난 소개 버튼을 연달아 누르지 않게 한다.
          if (last) finish();
          else if (!tooSoon()) introduce((next ?? first).id);
        }}
      >
        {!busy && upcoming && (
          <img
            className="size-7 shrink-0 rounded-md bg-white object-cover lg:size-9"
            src={upcoming.imageUrl}
            alt=""
          />
        )}
        <span className="min-w-0 truncate">
          {action}
          {!busy && next && (
            <>
              <span className="stage-separator"> · </span>
              <span className="stage-upcoming">{next.name}</span>
            </>
          )}
        </span>
        {next && (
          <NextIcon className="hidden size-5 shrink-0 min-[420px]:block" />
        )}
      </Button>
      <div className="stage-selection flex min-w-0 items-center justify-between gap-2">
        <CurrentItem
          product={introducing}
          label={
            introducing && products.current ? (
              <>
                <span className="stage-current-label">소개 중 · </span>
                <span
                  aria-label={
                    products.products.length + "개 중 " + position + "번째 상품"
                  }
                >
                  {position}/{products.products.length}
                </span>
                {startedAt && (
                  <>
                    {" "}
                    ·{" "}
                    <ProductTime
                      startedAt={startedAt}
                      offsetMs={products.current.offsetMs}
                    />
                  </>
                )}
              </>
            ) : undefined
          }
          empty={empty}
          error={error}
        />
        {introducing && next && (
          <Button
            tone="plain"
            disabled={busy}
            onClick={finish}
            className="shrink-0 px-2! text-body-14! leading-tight"
          >
            <span>
              상품 없이 <br />
              진행
            </span>
          </Button>
        )}
      </div>
    </div>
  );
}
