import { elapsed } from "../ui/format";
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
      <p className="p-4 text-body-14 text-dark-muted">
        이 방송에 담은 상품이 없어요.
      </p>
    );
  }

  return (
    <section
      aria-labelledby="host-products"
      // 누를 버튼이 없는 방송 전과 끝난 뒤에도 키보드로 목록을 넘겨 볼 수 있게 한다.
      tabIndex={0}
      className={`px-4 py-2 ${FOCUS}`}
    >
      <h2 id="host-products" className="mb-2 text-title-16 font-bold">
        소개할 상품
      </h2>
      <ol className="grid gap-2">
        {products.map((product, index) => {
          const shown = product.id === current?.productId ? current : null;
          const isCurrent = shown?.endedMs === null;
          return (
            <li
              key={product.id}
              aria-current={isCurrent || undefined}
              className={`flex items-center gap-2 rounded-xl border bg-dark-panel p-2 ${isCurrent ? "border-dark-text" : "border-dark-line"}`}
            >
              <b className="w-6 text-center tabular-nums">{index + 1}</b>
              <img
                src={product.imageUrl}
                alt=""
                className="size-12 rounded-lg bg-dark-placeholder object-cover"
              />
              <span className="min-w-0 flex-1 text-body-15 wrap-anywhere">
                {product.name}
                {isCurrent && (
                  <b className="block text-body-14 text-brand-400">
                    {live ? "소개 중" : "마지막에 소개"} ·{" "}
                    {elapsed(shown.offsetMs)}부터
                  </b>
                )}
                {shown && shown.endedMs !== null && (
                  <span className="block text-body-14 text-dark-muted">
                    설명 끝 · {elapsed(shown.offsetMs)}부터{" "}
                    {elapsed(shown.endedMs)}까지
                  </span>
                )}
              </span>
              {live && !monitoring && isCurrent && (
                <Button
                  tone="plain"
                  className="shrink-0"
                  disabled={busy}
                  onClick={() => finish()}
                >
                  설명 끝내기
                </Button>
              )}
              {live && !monitoring && !isCurrent && (
                <Button
                  tone="plain"
                  className="shrink-0"
                  aria-label={`${product.name} 소개하기`}
                  disabled={busy}
                  onClick={() => introduce(product.id)}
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
