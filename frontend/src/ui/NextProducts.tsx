import type { UseInfiniteQueryResult } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { Button } from "./parts";

type Props = Pick<
  UseInfiniteQueryResult,
  | "hasNextPage"
  | "fetchNextPage"
  | "isFetching"
  | "isFetchingNextPage"
  | "isFetchNextPageError"
  | "dataUpdatedAt"
>;

/** 끝에서 약 두 줄 앞에 오면 다음 묶음을 미리 읽는다. 실패하면 직접 다시 시도할 때까지 멈춘다. */
export function NextProducts({
  hasNextPage,
  fetchNextPage,
  isFetching,
  isFetchingNextPage,
  isFetchNextPageError,
  dataUpdatedAt,
}: Props) {
  const end = useRef<HTMLDivElement>(null);
  // 짧은 묶음이 와서 끝이 여전히 보이면 다시 관찰해 다음 묶음까지 이어 읽는다.
  useEffect(() => {
    const target = end.current;
    if (!target || !hasNextPage || isFetching || isFetchNextPageError) return;

    let active = true;
    const load = () => {
      if (!active) return;
      active = false;
      void fetchNextPage({ cancelRefetch: false });
    };
    if (typeof IntersectionObserver === "undefined") {
      const check = () => {
        if (
          target.getClientRects().length &&
          target.getBoundingClientRect().top <= window.innerHeight + 600
        )
          load();
      };
      window.addEventListener("scroll", check, { passive: true });
      window.addEventListener("resize", check);
      check();
      return () => {
        active = false;
        window.removeEventListener("scroll", check);
        window.removeEventListener("resize", check);
      };
    }
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) load();
      },
      { rootMargin: "0px 0px 600px" },
    );
    observer.observe(target);
    return () => {
      active = false;
      observer.disconnect();
    };
  }, [
    hasNextPage,
    isFetching,
    isFetchNextPageError,
    fetchNextPage,
    dataUpdatedAt,
  ]);

  if (!hasNextPage) return null;
  if (isFetchNextPageError)
    return (
      <div className="mt-6 flex flex-col items-center gap-2">
        <p role="alert" className="text-body-14 text-danger">
          다음 상품을 불러오지 못했어요.
        </p>
        <Button
          tone="plain"
          disabled={isFetching}
          onClick={() => void fetchNextPage({ cancelRefetch: false })}
        >
          다시 불러오기
        </Button>
      </div>
    );
  return (
    <div
      ref={end}
      role="status"
      className="mt-4 flex min-h-11 items-center justify-center gap-2 text-body-14 font-semibold text-gray-500"
    >
      {isFetchingNextPage && (
        <>
          <span
            aria-hidden
            className="size-4 rounded-full border-2 border-brand-400 border-t-brand-600 motion-safe:animate-spin"
          />
          상품을 더 불러오고 있어요
        </>
      )}
    </div>
  );
}
