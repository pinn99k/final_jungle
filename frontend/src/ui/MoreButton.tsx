import type { UseInfiniteQueryResult } from "@tanstack/react-query";
import { Button } from "./parts";

/** 상품 목록 아래에서 이어서 더 읽는다. 더 없으면 아무것도 없다. */
export function MoreButton({
  hasNextPage,
  fetchNextPage,
  isFetchingNextPage,
  isFetchNextPageError,
}: Pick<
  UseInfiniteQueryResult,
  | "hasNextPage"
  | "fetchNextPage"
  | "isFetchingNextPage"
  | "isFetchNextPageError"
>) {
  if (!hasNextPage) return null;
  return (
    <div className="mt-10 flex flex-col items-center gap-2">
      <Button
        tone="plain"
        onClick={() => fetchNextPage()}
        disabled={isFetchingNextPage}
        className="min-w-36"
      >
        {isFetchingNextPage ? "불러오는 중" : "상품 더 보기"}
      </Button>
      {isFetchNextPageError && (
        <p role="alert" className="text-body-14 text-danger">
          상품을 더 불러오지 못했어요. 다시 눌러 주세요.
        </p>
      )}
    </div>
  );
}
