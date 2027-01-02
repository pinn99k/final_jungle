import { elapsed, won } from "../ui/format";
import { Button, FOCUS, Notice } from "../ui/parts";
import type { Introduce } from "./useIntroduce";

type Props = { products: Introduce; live: boolean; monitoring: boolean };

/** 소개할 순서. 순서대로 넘기는 버튼은 NextProduct에 있고, 여기서는 아무 상품이나 골라 소개한다. */
export function HostProducts({ products: state, live, monitoring }: Props) {
  const { products, current, busy, introduce, finish } = state;
  if (state.loading) return <Notice>상품을 불러오는 중</Notice>;
  if (state.unread) {
    return <Notice onRetry={state.refetch}>{state.unread.message}</Notice>;
  }
  if (products.length === 0) {
    return (
      <p className="p-4 text-body-14 text-gray-500">
        이 방송에 담은 상품이 없어요.
      </p>
    );
  }

  return (
    <section
      aria-labelledby="host-products"
      // 누를 버튼이 없는 방송 전과 끝난 뒤에도 키보드로 목록을 넘겨 볼 수 있게 한다.
      tabIndex={0}
      className={`stage-products px-4 py-2 focus-visible:-outline-offset-2! ${FOCUS}`}
    >
      <div
        className={
          live && !monitoring
            ? "flex min-h-11 items-center justify-between gap-2"
            : undefined
        }
      >
        <h2
          id="host-products"
          className="mb-1 text-title-16 font-extrabold lg:mb-2"
        >
          {live && !monitoring ? (
            <span className="sr-only">상품 순서</span>
          ) : (
            <>
              상품 순서{" "}
              <span className="ml-1 text-brand-600 tabular-nums">
                {products.length}
              </span>
            </>
          )}
          {live && (
            <span
              className={`text-caption-13 font-semibold text-gray-500 tabular-nums ${monitoring ? "float-right" : ""}`}
            >
              소개한 상품{" "}
              {products.filter((p) => state.introduced.has(p.id)).length}/
              {products.length}
            </span>
          )}
        </h2>
        {live &&
          !monitoring &&
          (state.introducing ? (
            <Button
              tone="plain"
              disabled={busy}
              onClick={finish}
              className="shrink-0"
              aria-label="자유 토크 시작"
            >
              자유 토크
            </Button>
          ) : (
            <b className="text-body-14 text-brand-600">자유 토크 중</b>
          ))}
      </div>
      <ol className="divide-y divide-gray-200">
        {products.map((product, index) => {
          const shown = product.id === current?.productId ? current : null;
          const isCurrent = shown?.endedMs === null;
          const wasShown = state.introduced.has(product.id);
          const action = isCurrent
            ? "설명 끝내기"
            : wasShown
              ? "다시 소개"
              : "소개하기";
          return (
            <li
              key={product.id}
              aria-current={isCurrent || undefined}
              className={`flex min-h-15 items-center gap-2 py-2 max-lg:-mx-2 max-lg:px-2 lg:gap-4 lg:px-3 ${isCurrent ? "rounded-lg bg-brand-50" : ""}`}
            >
              <b
                className={`w-4 shrink-0 text-center text-body-14 tabular-nums lg:w-6 ${isCurrent ? "text-brand-600" : "text-gray-500"}`}
              >
                {index + 1}
              </b>
              <span className="work-thumbnail size-11 shrink-0 lg:size-13">
                <img src={product.imageUrl} alt="" className="size-full" />
              </span>
              <span className="min-w-0 flex-1 text-body-15 break-keep wrap-anywhere">
                <b>{product.name}</b>
                <span className="flex flex-wrap gap-x-3 text-caption-13 text-gray-500 tabular-nums">
                  <span>{won(product.price)}</span>
                  {!shown &&
                    live &&
                    (wasShown ? (
                      <span>소개 완료</span>
                    ) : state.next?.id === product.id ? (
                      <b className="text-brand-600">다음 상품</b>
                    ) : (
                      <span>소개 전</span>
                    ))}
                  {isCurrent && (
                    <b className="text-brand-600">
                      {live ? "소개 중" : "마지막에 소개"} ·{" "}
                      {elapsed(shown.offsetMs)}부터
                    </b>
                  )}
                  {shown && shown.endedMs !== null && (
                    <span>
                      설명 끝 · {elapsed(shown.offsetMs)}부터{" "}
                      {elapsed(shown.endedMs)}까지
                    </span>
                  )}
                </span>
              </span>
              {live && !monitoring && (
                <Button
                  tone="plain"
                  className="w-24 shrink-0 px-2! lg:w-28"
                  aria-label={`${product.name} ${action}`}
                  disabled={busy}
                  onClick={() => (isCurrent ? finish() : introduce(product.id))}
                >
                  {action}
                </Button>
              )}
            </li>
          );
        })}
      </ol>
    </section>
  );
}
