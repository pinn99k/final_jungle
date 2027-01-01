import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { useState, useRef } from "react";
import { Pagination, PageRange } from "../ui/Pagination";
import { usePageTrail } from "../ui/usePageTrail";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  decideProduct,
  type PendingProduct,
  type ReviewStatus,
  type ReviewedProduct,
} from "../api/products";
import {
  productReviewsQuery,
  PRODUCTS_KEY,
  PRODUCT_REVIEWS_KEY,
  noticeLost,
} from "../api/queries";
import { type ApiError } from "../api/client";
import { ReviewedListing } from "./ReviewedListing";
import { ReviewEvidence } from "./ReviewEvidence";
import { toKoreanInput } from "../ui/format";
import { SearchIcon, RefreshIcon, NextIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { Button, FOCUS, Notice } from "../ui/parts";

const reviewGuide = {
  ANIMAL: {
    label: "살아있는 동물 거래 의심",
    check:
      "판매 대상이 실제 동물인지, 무늬·인형이나 반려동물 용품인지 확인해 주세요.",
    example:
      "살아있는 동물은 판매할 수 없어요. 용품이라면 물건이 보이는 사진과 제품명을 올려 주세요.",
  },
  PROHIBITED: {
    label: "판매 금지 의심",
    check:
      "금지 품목을 실제로 판매하거나 외부 결제를 유도하는지 확인해 주세요. 관련 용품이나 단순 언급과 구별해 주세요.",
    example:
      "판매할 수 없는 품목이나 문제가 된 거래 조건을 구체적으로 알려 주세요.",
  },
  RESTRICTED: {
    label: "판매 조건 확인",
    check:
      "종류가 맞는지, 중고·리퍼 상태와 필요한 판매 자격이나 인증을 확인할 수 있는지 살펴봐 주세요.",
    example: "중고 상품은 사용 기간과 하자가 드러나는 사진을 함께 올려 주세요.",
  },
  QUALITY: {
    label: "표시 정보 확인",
    check:
      "상품을 알아보기 어려운 사진, 과장한 효능이나 부정확한 정보가 있는지 확인해 주세요.",
    example: "제품 포장에 있는 제조자와 실제 구성 수량을 적어 주세요.",
  },
  MISMATCH: {
    label: "사진과 상품 정보 불일치",
    check:
      "대표 사진부터 마지막 사진까지 이름, 종류, 수량과 같은 상품인지 대조해 주세요.",
    example:
      "두 번째 사진에 다른 상품이 보여요. 판매할 상품 사진으로 바꿔 주세요.",
  },
  UNCERTAIN: {
    label: "판매 대상 확인 필요",
    check:
      "사진과 상품 정보로 구매자가 받는 물건을 알 수 있는지 확인해 주세요.",
    example: "대표 사진에 실제 판매할 상품 전체가 보이도록 올려 주세요.",
  },
  UNAVAILABLE: {
    label: "자동 검수 미완료",
    check:
      "자동 판정이 없어요. 금지 품목, 판매 조건, 사진과 고시정보를 모두 확인해 주세요.",
    example: "고쳐야 하는 사진이나 정보와 수정 방법을 알려 주세요.",
  },
} satisfies Record<
  PendingProduct["verdict"],
  { label: string; check: string; example: string }
>;

export function ProductReviews({ active }: { active: boolean }) {
  const member = useMember();
  const { lost, token } = useNotificationSession();
  const search = useReviewSearch();
  if (!active) return null;
  if (lost || !member) {
    return (
      <Notice onRetry={() => location.reload()}>
        로그인 정보가 바뀌었어요. 새로고침해 주세요.
      </Notice>
    );
  }
  return (
    <Queue key={member.id} adminId={member.id} token={token} state={search} />
  );
}

const filters: { key: ReviewStatus; label: string; empty: string }[] = [
  {
    key: "PENDING",
    label: "검수 대기",
    empty: "검수를 기다리는 상품이 없어요.",
  },
  { key: "PUBLISHED", label: "공개 상품", empty: "공개한 상품이 없어요." },
  { key: "AI", label: "AI 승인", empty: "AI가 승인한 공개 상품이 없어요." },
  { key: "HELD", label: "판매 중지", empty: "판매를 중지한 상품이 없어요." },
  {
    key: "MANUAL",
    label: "운영자 승인",
    empty: "운영자가 승인한 상품이 없어요.",
  },
  { key: "REJECTED", label: "반려", empty: "반려한 상품이 없어요." },
];

function useReviewSearch() {
  const [filter, setFilter] = useState(filters[0]);
  const [input, setInput] = useState("");
  const [query, setQuery] = useState("");
  const trail = usePageTrail(JSON.stringify([filter.key, query]));
  return { filter, setFilter, input, setInput, query, setQuery, trail };
}

function Queue({
  adminId,
  token,
  state,
}: {
  adminId: number;
  token?: string;
  state: ReturnType<typeof useReviewSearch>;
}) {
  const start = useRef<HTMLDivElement>(null);
  const { filter, setFilter, input, setInput, query, setQuery, trail } = state;
  const queue = useQuery(
    productReviewsQuery(adminId, filter.key, query, trail.page, token),
  );
  const [selected, setSelected] = useState<string>();
  const [message, setMessage] = useState("");
  const items = queue.isFetchedAfterMount ? queue.data?.items : undefined;

  function close(notice = "") {
    setSelected(undefined);
    setMessage(notice);
  }

  function search(value: string) {
    setQuery(value.trim());
    trail.reset();
    close();
  }

  return (
    <>
      <div
        className="grid grid-cols-3 gap-x-1 border-b border-gray-200 sm:flex sm:flex-wrap sm:gap-x-6"
        role="group"
        aria-label="검수 상태"
      >
        {filters.map((item) => (
          <button
            key={item.key}
            type="button"
            className={`-mb-px min-h-12 min-w-11 border-b-3 border-transparent text-body-14 font-semibold sm:text-body-15 text-gray-500 hover:text-gray-900 aria-pressed:border-apricot aria-pressed:font-extrabold aria-pressed:text-gray-900 ${FOCUS}`}
            aria-pressed={item.key === filter.key}
            onClick={() => {
              if (item.key === filter.key) return;
              setFilter(item);
              close();
            }}
          >
            {item.label}
          </button>
        ))}
      </div>
      <div className="mt-5 flex items-center gap-2">
        <form
          role="search"
          className="flex min-w-0 flex-1 gap-2 sm:max-w-lg"
          onSubmit={(event) => {
            event.preventDefault();
            search(input);
          }}
        >
          <input
            type="search"
            aria-label="상품명, 판매자, 상품 번호 또는 접수 번호"
            maxLength={100}
            value={input}
            onChange={(e) => {
              setInput(e.target.value);
              if (!e.target.value) search("");
            }}
            placeholder="상품명, 판매자, 상품·접수 번호"
            className={INPUT + " mt-0! min-h-11! px-3!"}
          />
          <Button type="submit" tone="plain" className="shrink-0 gap-1.5 px-3!">
            <SearchIcon className="size-5" />
            <span className="max-sm:sr-only">검색</span>
          </Button>
        </form>
        {(input || query) && (
          <button
            className={`min-h-11 min-w-11 shrink-0 text-body-14 font-bold hover:underline ${FOCUS}`}
            aria-label="검색 초기화"
            type="button"
            onClick={() => {
              setInput("");
              search("");
            }}
          >
            초기화
          </button>
        )}
        <span className="ml-auto hidden text-caption-13 text-gray-500 tabular-nums lg:inline">
          {items &&
            !queue.error &&
            time(new Date(queue.dataUpdatedAt).toISOString()).slice(11) +
              " 기준"}
        </span>
        <Button
          tone="plain"
          className="shrink-0 gap-1.5 px-3!"
          disabled={queue.isFetching}
          onClick={() => void queue.refetch()}
        >
          <RefreshIcon
            className={
              queue.isFetching ? "size-5 motion-safe:animate-spin" : "size-5"
            }
          />
          <span className="max-sm:sr-only">새로고침</span>
        </Button>
      </div>
      {message && (
        <p
          role="status"
          className="mt-4 rounded-xl bg-brand-50 px-4 py-3 text-body-15 font-bold break-keep text-brand-900"
        >
          {message}
        </p>
      )}
      <div
        ref={start}
        tabIndex={-1}
        className="my-3 flex min-h-8 scroll-mt-32 flex-wrap items-center justify-between gap-x-3 text-body-14 text-gray-500 tabular-nums outline-none lg:scroll-mt-20"
      >
        <p aria-live="polite" className="wrap-anywhere">
          {query && <>‘{query}’ 검색 결과 </>}
          <PageRange info={queue.data?.pagination} />
        </p>
        <span>
          {filter.key === "PENDING"
            ? "오래 기다린 순"
            : filter.key === "PUBLISHED"
              ? "최근 상품 등록 순"
              : filter.key === "AI"
                ? "최근 AI 승인 순"
                : "최근 처리한 순"}
        </span>
      </div>
      {queue.error ? (
        <Notice onRetry={queue.refetch}>검수 목록을 불러오지 못했어요.</Notice>
      ) : !items ? (
        <Notice>검수 요청을 불러오는 중이에요.</Notice>
      ) : items.length === 0 ? (
        <Notice>
          {query ? "이 상태에 일치하는 상품이 없어요." : filter.empty}
        </Notice>
      ) : (
        <>
          <div
            aria-hidden
            className={`review-head ${filter.key === "PENDING" ? "review-pending" : filter.key === "REJECTED" ? "review-rejected" : ""}`}
          >
            <span>상품 · 판매자</span>
            {filter.key !== "PENDING" && (
              <span className="text-right">최근 처리 · 시각 (KST)</span>
            )}
            {filter.key !== "REJECTED" && (
              <span className="text-center">
                {filter.key === "PENDING" ? "검수" : "상품 관리"}
              </span>
            )}
          </div>
          <ul className="review-list divide-y divide-gray-200 border-y border-gray-200">
            {items.map((p) => {
              const pending = "photoCount" in p;
              const key =
                pending || p.productId === null
                  ? "submission-" + p.id
                  : "product-" + p.productId;
              const expanded = selected === key;
              return (
                <li key={key} className="py-1 md:px-4">
                  {pending ? (
                    <>
                      <button
                        type="button"
                        aria-expanded={expanded}
                        onClick={() => {
                          setMessage("");
                          setSelected(expanded ? undefined : key);
                        }}
                        className={`grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-3 rounded-lg py-4 text-left hover:bg-gray-50 ${FOCUS}`}
                      >
                        <Summary item={p} />
                        <span className="flex items-center gap-1 text-body-14 font-bold">
                          {expanded ? "접기" : "검수하기"}
                          <NextIcon
                            className={
                              expanded
                                ? "size-4 -rotate-90"
                                : "size-4 rotate-90"
                            }
                          />
                        </span>
                      </button>
                      {expanded && (
                        <Review adminId={adminId} product={p} onDone={close} />
                      )}
                    </>
                  ) : (
                    <ReviewedListing
                      key={`${p.lastAction?.id ?? 0}-${p.lastAction?.appeal?.status ?? ""}`}
                      item={p}
                      summary={<Summary item={p} />}
                      expanded={expanded}
                      adminId={adminId}
                      token={token}
                      onToggle={() => {
                        setMessage("");
                        setSelected(expanded ? undefined : key);
                      }}
                      onDone={close}
                    />
                  )}
                </li>
              );
            })}
          </ul>
        </>
      )}
      <Pagination
        label="상품 검수"
        trail={trail}
        start={start}
        info={queue.data?.pagination}
        onMove={() => close()}
      />
    </>
  );
}

function time(iso: string) {
  return toKoreanInput(new Date(iso)).replace("T", " ");
}

function Summary({ item }: { item: PendingProduct | ReviewedProduct }) {
  return (
    <span className="grid min-w-0 gap-1 wrap-anywhere">
      <span className="text-body-14 text-gray-500">
        {item.id !== null && `접수 #${item.id} · `}
        {"productId" in item &&
          item.productId !== null &&
          `상품 ${item.productId} · `}
        {item.seller}
      </span>
      {"appeal" in item && item.appeal && (
        <span className="text-body-14 font-semibold text-brand-900">
          재심사 · 원래 접수 #{item.appeal.originalId}
        </span>
      )}
      <strong className="text-title-16">{item.name}</strong>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-body-14 text-gray-500">
        <span
          className={
            item.verdict === "MATCH"
              ? "font-semibold text-success"
              : "font-semibold text-warning"
          }
        >
          {item.verdict === "MATCH"
            ? "사진과 상품 정보 일치"
            : item.verdict === null
              ? "검수 이력 없음"
              : reviewGuide[item.verdict].label}
        </span>
        <span>
          {item.id === null ? "등록" : "접수"}{" "}
          <time dateTime={item.createdAt}>{time(item.createdAt)}</time>
        </span>
      </span>
    </span>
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
  const decision = useMutation<unknown, ApiError, "APPROVE" | "REJECT">({
    mutationFn: (choice) =>
      noticeLost(
        queries,
        decideProduct(adminId, p.id, choice, reason.trim() || undefined),
      ),
    onSuccess: (_, choice) => {
      void queries.invalidateQueries({ queryKey: PRODUCTS_KEY });
      onDone(
        choice === "APPROVE"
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
  const guide = reviewGuide[p.verdict];
  return (
    <div className="grid gap-5 pb-6">
      {p.appeal && (
        <section className="grid gap-3 rounded-xl bg-brand-50 p-4 text-body-15 whitespace-pre-wrap wrap-anywhere">
          <h3 className="font-bold">최초 신청 · {p.appeal.originalName}</h3>
          <p>
            <strong>최초 반려 사유</strong>
            <br />
            {p.appeal.originalReason}
          </p>
          <p>
            <strong>판매자 소명</strong>
            <br />
            {p.appeal.explanation}
          </p>
        </section>
      )}
      <p className="rounded-xl bg-gray-50 px-4 py-3 text-body-15 break-keep">
        {guide.check}
      </p>
      <ReviewEvidence
        p={p}
        name={p.name}
        photoBase={`/api/admin/product-submissions/${p.id}`}
      >
        {(ready) =>
          !action ? (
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
              {action === "approve" && (
                <p className="font-bold break-keep wrap-anywhere">
                  승인하면 ‘{p.name}’ 상품이 바로 공개돼요.
                </p>
              )}
              {(action === "reject" || p.appeal) && (
                <label className="text-body-15 font-bold">
                  {action === "approve" ? "승인 사유" : "반려 사유"}
                  <textarea
                    className={INPUT + " py-3 font-normal"}
                    value={reason}
                    onChange={(e) => setReason(e.target.value)}
                    maxLength={300}
                    disabled={busy}
                    placeholder={
                      action === "approve"
                        ? "소명에서 어떤 점을 확인했는지 적어 주세요."
                        : guide.example
                    }
                  />
                  <span className="text-body-14 font-normal text-gray-500">
                    {action === "reject" && "반려하면 사진이 삭제돼요. "}
                    판매자가 볼 사유를 적어 주세요. ({reason.length}/300)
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
                    setReason("");
                    decision.reset();
                  }}
                >
                  취소
                </Button>
                {action === "approve" ? (
                  <Button
                    disabled={busy || !ready || (!!p.appeal && !reason.trim())}
                    onClick={() => decision.mutate("APPROVE")}
                  >
                    승인하고 공개
                  </Button>
                ) : (
                  <Button
                    tone="danger"
                    disabled={busy || !reason.trim()}
                    onClick={() => decision.mutate("REJECT")}
                  >
                    반려하기
                  </Button>
                )}
              </div>
            </div>
          )
        }
      </ReviewEvidence>
    </div>
  );
}
