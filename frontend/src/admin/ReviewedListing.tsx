import { useRef, useState, type ReactNode } from "react";
import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import {
  changePublication,
  holdCategories,
  type HoldCategory,
  type ReviewAction,
  type ReviewedProduct,
} from "../api/products";
import {
  noticeLost,
  productQuery,
  PRODUCTS_KEY,
  PRODUCT_REVIEWS_KEY,
  reviewActionsQuery,
  reviewDetailsQuery,
  showcaseKey,
  liveBroadcastsQuery,
} from "../api/queries";
import { toKoreanInput } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { Button, Notice } from "../ui/parts";
import { ReviewEvidence } from "./ReviewEvidence";

type Props = {
  item: ReviewedProduct;
  adminId: number;
  token?: string;
  onDone: (message: string) => void;
};

function Time({ iso }: { iso: string }) {
  return (
    <time className="text-gray-500 tabular-nums" dateTime={iso}>
      {toKoreanInput(new Date(iso)).replace("T", " ")}
    </time>
  );
}

export function ReviewedListing({
  item,
  summary,
  expanded,
  onToggle,
  adminId,
  token,
  onDone,
}: Props & { summary: ReactNode; expanded: boolean; onToggle: () => void }) {
  const [stopping, setStopping] = useState(false);
  const last = item.lastAction;
  const held = last?.decision === "HOLD";
  const pending = last?.appeal?.status === "PENDING";
  const reason = item.reason ?? (held ? last.reason : null);
  return (
    <div className="grid gap-3 py-4">
      <div
        className={`review-row grid items-center gap-3 ${item.productId === null ? "review-rejected" : ""}`}
      >
        {summary}
        <span className="flex flex-wrap items-center gap-2 text-body-14 break-keep wrap-anywhere md:max-w-xs md:flex-col md:items-end md:gap-1 md:text-right">
          <strong>
            {last?.reviewer ??
              item.reviewer ??
              (item.id === null ? "기존 상품" : "AI")}{" "}
            ·{" "}
            {last
              ? held
                ? pending
                  ? "이의제기 접수"
                  : last.appeal?.status === "KEPT"
                    ? "중지 유지"
                    : "판매 중지"
                : "재승인"
              : item.productId === null
                ? "반려"
                : item.id === null
                  ? "공개"
                  : "승인"}
          </strong>
          <Time iso={last?.createdAt ?? item.decidedAt ?? item.createdAt} />
        </span>
        {item.productId !== null && (
          <div className="flex flex-wrap gap-2">
            <Button
              aria-expanded={expanded}
              onClick={() => {
                setStopping(false);
                onToggle();
              }}
              tone="plain"
              className="grow gap-1 px-3! text-body-14!"
            >
              {expanded
                ? "접기"
                : pending
                  ? "이의제기 검토"
                  : held
                    ? "재승인 검토"
                    : "상품 확인"}
              <NextIcon
                className={expanded ? "size-4 -rotate-90" : "size-4 rotate-90"}
              />
            </Button>
            {!held && !(stopping && expanded) && (
              <Button
                tone="plain"
                aria-label={`${item.name} 판매 중지`}
                className="grow px-3! text-body-14! text-danger!"
                onClick={() => {
                  setStopping(true);
                  if (!expanded) onToggle();
                }}
              >
                판매 중지
              </Button>
            )}
          </div>
        )}
      </div>
      {item.originalId && (
        <p className="text-body-14 whitespace-pre-wrap wrap-anywhere">
          <strong>재심사 · 원래 접수 #{item.originalId}</strong>
          {item.approvalReason && <> · 승인 사유 {item.approvalReason}</>}
        </p>
      )}
      {reason && (!expanded || !held) && (
        <div className="rounded-xl bg-gray-50 px-4 py-3 text-body-15">
          <strong className="text-body-14 text-danger">
            {held
              ? "판매 중지 사유 · " +
                (last.category ? holdCategories[last.category] : "미분류")
              : "반려 사유"}
          </strong>
          <p className="mt-1 whitespace-pre-wrap wrap-anywhere">{reason}</p>
        </div>
      )}
      {expanded && item.productId !== null && (
        <>
          {!held && stopping && (
            <PublicationForm
              item={item}
              adminId={adminId}
              onDone={onDone}
              onCancel={() => setStopping(false)}
            />
          )}
          {last && <Actions adminId={adminId} token={token} item={item} />}
          <Inspection
            item={item}
            adminId={adminId}
            token={token}
            onDone={onDone}
          />
        </>
      )}
    </div>
  );
}

function Actions({ item, adminId, token }: Omit<Props, "onDone">) {
  const actions = useInfiniteQuery(
    reviewActionsQuery(adminId, item.productId!, token),
  );
  if (!actions.data || !actions.isFetchedAfterMount)
    return actions.error ? (
      <Notice onRetry={actions.refetch}>이전 조치를 불러오지 못했어요.</Notice>
    ) : (
      <Notice>조치 이력을 불러오는 중이에요.</Notice>
    );
  return (
    <section className="grid gap-2 py-2 text-body-14" aria-label="조치 이력">
      <h3 className="text-title-16 font-bold">조치 이력</h3>
      <p>
        {item.decidedAt ? (
          <>
            최초 {item.reviewer ?? "AI"} 승인 · <Time iso={item.decidedAt} />
          </>
        ) : (
          "검수 도입 전 등록 상품"
        )}
      </p>
      <ol className="divide-y divide-gray-200">
        {actions.data.pages
          .flatMap((page) => page.items)
          .map((action) => (
            <li key={action.id} className="grid gap-1 py-2 wrap-anywhere">
              <span>
                <strong>
                  {action.decision === "HOLD"
                    ? "판매 중지 · " +
                      (action.category
                        ? holdCategories[action.category]
                        : "미분류")
                    : "재승인"}
                </strong>{" "}
                · {action.reviewer} · <Time iso={action.createdAt} />
              </span>
              <p className="whitespace-pre-wrap">{action.reason}</p>
              {action.appeal && action.appeal.status !== "PENDING" && (
                <div className="grid gap-1 whitespace-pre-wrap">
                  <p>판매자 소명 · {action.appeal.explanation}</p>
                  <strong>
                    {action.appeal.status === "KEPT"
                      ? "중지 유지"
                      : "판매 재개"}{" "}
                    · {action.appeal.reviewer}{" "}
                    {action.appeal.decidedAt && (
                      <Time iso={action.appeal.decidedAt} />
                    )}
                  </strong>
                  <p>{action.appeal.reason}</p>
                </div>
              )}
            </li>
          ))}
      </ol>
      {actions.error && (
        <p role="alert" className="text-danger">
          조치 이력을 모두 불러오지 못했어요.
        </p>
      )}
      {actions.hasNextPage && (
        <Button
          tone="plain"
          disabled={actions.isFetching}
          onClick={() => void actions.fetchNextPage()}
        >
          이전 조치 더 보기
        </Button>
      )}
    </section>
  );
}

function Evidence({
  action,
  onReady,
}: {
  action: ReviewAction;
  onReady: () => void;
}) {
  const loaded = useRef(new Set<number>());
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const appeal = action.appeal!;
  return (
    <section className="grid min-w-0 gap-3 rounded-xl bg-brand-50 p-4 text-body-15 wrap-anywhere">
      <h3 className="font-bold">
        판매자 소명 · <Time iso={appeal.createdAt} />
      </h3>
      <p className="whitespace-pre-wrap">{appeal.explanation}</p>
      {appeal.photoCount > 0 && (
        <>
          <p className="text-body-14">
            증빙 사진 {appeal.photoCount}장 · 결정 후 삭제돼요.
          </p>
          <div className="grid gap-3 sm:grid-cols-3">
            {Array.from({ length: appeal.photoCount }, (_, i) => (
              <img
                key={attempt + "-" + i}
                src={`/api/admin/product-holds/${action.id}/images/${i}`}
                className="aspect-square w-full rounded-lg bg-white object-contain"
                alt={`증빙 사진 ${i + 1}`}
                onLoad={() => {
                  loaded.current.add(i);
                  if (loaded.current.size === appeal.photoCount) onReady();
                }}
                onError={() => setFailed(true)}
              />
            ))}
          </div>
          {failed && (
            <Notice
              onRetry={() => {
                loaded.current.clear();
                setFailed(false);
                setAttempt(attempt + 1);
              }}
            >
              증빙 사진을 불러오지 못했어요.
            </Notice>
          )}
        </>
      )}
    </section>
  );
}

function Inspection({ item, adminId, token, onDone }: Props) {
  const detail = useQuery(reviewDetailsQuery(adminId, item.productId!, token));
  const [choice, setChoice] = useState<"KEEP" | "LIFT" | "RESTORE">();
  const last = item.lastAction;
  const pending = last?.appeal?.status === "PENDING";
  const [evidenceReady, setEvidenceReady] = useState(!last?.appeal?.photoCount);
  if (detail.error)
    return (
      <Notice onRetry={detail.refetch}>상품 정보를 불러오지 못했어요.</Notice>
    );
  if (!detail.data || !detail.isFetchedAfterMount)
    return <Notice>상품 정보를 불러오는 중이에요.</Notice>;
  return (
    <div className="grid gap-5 pb-2">
      {pending && (
        <Evidence action={last} onReady={() => setEvidenceReady(true)} />
      )}
      <ReviewEvidence
        p={detail.data}
        name={item.name}
        photoBase={`/api/admin/products/${item.productId}`}
      >
        {(ready) =>
          last?.decision === "HOLD" &&
          (choice ? (
            <PublicationForm
              item={item}
              adminId={adminId}
              onDone={onDone}
              onCancel={() => setChoice(undefined)}
              decision={choice}
              disabled={!ready || !evidenceReady}
            />
          ) : (
            <div className="flex flex-wrap justify-end gap-2">
              {pending && (
                <Button
                  tone="plain"
                  disabled={!evidenceReady}
                  onClick={() => setChoice("KEEP")}
                >
                  중지 유지 사유 작성
                </Button>
              )}
              <Button
                disabled={!ready || !evidenceReady}
                onClick={() => setChoice(pending ? "LIFT" : "RESTORE")}
              >
                재승인 사유 작성
              </Button>
            </div>
          ))
        }
      </ReviewEvidence>
    </div>
  );
}

function PublicationForm({
  item,
  adminId,
  onDone,
  onCancel,
  disabled,
  decision = "HOLD",
}: Omit<Props, "token"> & {
  decision?: "HOLD" | "KEEP" | "LIFT" | "RESTORE";
  onCancel: () => void;
  disabled?: boolean;
}) {
  const queries = useQueryClient();
  const [reason, setReason] = useState("");
  const [category, setCategory] = useState<HoldCategory | "">("");
  const keep = decision === "KEEP";
  const restore = decision === "RESTORE" || decision === "LIFT";
  const action = keep ? "중지 유지" : restore ? "재승인" : "판매 중지";
  const save = useMutation({
    mutationFn: () =>
      noticeLost(
        queries,
        changePublication(
          adminId,
          item.productId!,
          decision,
          reason.trim(),
          item.lastAction?.id ?? 0,
          category || undefined,
        ),
      ),
    onSuccess: () => {
      if (item.productId === null) return;
      for (const queryKey of [
        PRODUCTS_KEY,
        productQuery(item.productId).queryKey,
        showcaseKey,
        liveBroadcastsQuery.queryKey,
      ]) {
        void queries.invalidateQueries({ queryKey });
      }
      onDone(
        keep
          ? "판매 중지를 유지하고 사유를 전달했어요."
          : restore
            ? "재승인해 상품을 다시 공개했어요."
            : "상품을 비공개로 바꾸고 새 주문을 막았어요. 판매 중지에서 재승인할 수 있어요.",
      );
    },
    onError: (error) => {
      if (error.code === "INVALID_STATE" || error.code === "NOT_FOUND")
        onDone("다른 운영자가 먼저 처리했어요. 최신 상태를 확인해 주세요.");
    },
    onSettled: () =>
      queries.invalidateQueries({ queryKey: PRODUCT_REVIEWS_KEY }),
  });
  return (
    <div className="grid gap-3 rounded-xl bg-gray-50 p-4 text-body-15">
      <p className="font-bold break-keep wrap-anywhere">
        {keep
          ? "판매 중지를 유지해요. 판매자는 같은 중지 건에 다시 이의를 제기할 수 없어요."
          : restore
            ? `‘${item.name}’ 상품을 다시 공개하고 남은 재고를 판매해요.`
            : `‘${item.name}’ 상품을 비공개로 바꾸고 새 주문을 막아요. 기존 주문과 재고는 유지돼요.`}
      </p>
      {decision === "HOLD" && (
        <label className="grid gap-2 font-bold">
          중지 사유 분류
          <select
            className={INPUT + " bg-white font-normal"}
            required
            value={category}
            disabled={save.isPending}
            onChange={(e) => setCategory(e.target.value as HoldCategory | "")}
          >
            <option value="">분류를 선택해 주세요</option>
            {Object.entries(holdCategories).map(([key, label]) => (
              <option key={key} value={key}>
                {label}
              </option>
            ))}
          </select>
        </label>
      )}
      <label className="font-bold">
        {action} 사유
        <textarea
          className={INPUT + " py-3 font-normal"}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          maxLength={300}
          disabled={save.isPending}
          placeholder={
            restore
              ? "다시 판매해도 되는 근거를 적어 주세요."
              : "판매자에게 전달할 사유를 구체적으로 적어 주세요."
          }
        />
      </label>
      <span className="text-body-14 text-gray-500">
        {decision === "RESTORE"
          ? "운영자 이력에 남아요."
          : "판매자에게도 보여요."}{" "}
        ({reason.length}/300)
      </span>
      {save.error && (
        <p role="alert" className="text-danger">
          {save.error.message}
        </p>
      )}
      <div className="flex flex-wrap justify-end gap-2">
        <Button tone="plain" disabled={save.isPending} onClick={onCancel}>
          취소
        </Button>
        <Button
          tone={restore ? "primary" : "danger"}
          disabled={
            disabled ||
            save.isPending ||
            !reason.trim() ||
            (decision === "HOLD" && !category)
          }
          onClick={() => save.mutate()}
        >
          {save.isPending
            ? "처리 중"
            : keep
              ? "중지 유지 확정"
              : restore
                ? "재승인하고 공개"
                : "판매 중지 확정"}
        </Button>
      </div>
    </div>
  );
}
