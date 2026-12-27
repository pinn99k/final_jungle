import { Button } from "../ui/parts";
import { SMALL } from "./Stage";
import type { Introduce } from "./useIntroduce";

/** 방송 중에 늘 같은 자리에 있는, 다음 상품으로 넘기는 버튼과 지금 소개하는 상품. */
export function NextProduct({ products }: { products: Introduce }) {
  const { introducing, next, busy, error, introduce } = products;
  return (
    <div className="flex h-full flex-col gap-2 lg:grid lg:grid-cols-2 lg:items-start lg:gap-3">
      <Button
        className="w-full"
        disabled={busy || !next}
        onClick={() => next && introduce(next.id)}
      >
        <span className="truncate">
          {next ? `다음 상품: ${next.name}` : "마지막 상품이에요"}
        </span>
      </Button>
      <div className="min-w-0">
        {/* 못 넘겼다는 말도 같은 줄에 적어 아래가 밀리지 않게 한다. */}
        {error ? (
          <p role="alert" className="truncate text-body-14 text-dark-danger">
            {error}
          </p>
        ) : (
          <p className="text-body-14 text-brand-400">지금 소개 중</p>
        )}
        {/* 쇼호스트는 상품을 들고 떨어져 서 있어서, 지금 무엇을 소개하는지는 멀리서도 읽혀야 한다. */}
        <p
          role="status"
          className={`font-bold break-keep wrap-anywhere ${SMALL ? "line-clamp-2 text-heading-20 lg:text-heading-28" : "line-clamp-1 text-heading-28 lg:line-clamp-2"}`}
        >
          {introducing ? introducing.name : "없음"}
        </p>
      </div>
    </div>
  );
}
