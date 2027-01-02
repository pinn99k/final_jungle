import {
  useInfiniteQuery,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import { useState } from "react";
import { ApiError } from "../api/client";
import { answerInquiries, type Inbox, type Inquiry } from "../api/inquiries";
import { INQUIRIES, inquiriesQuery, noticeLost } from "../api/queries";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { optionName, withOption } from "../products/optionChoice";
import { Field, FieldError } from "../ui/Field";
import { koreanTime } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { MoreButton } from "../ui/MoreButton";
import { Button, FOCUS, Notice } from "../ui/parts";
import { PublishQa } from "./ProductQas";
import { VoiceDraft } from "./VoiceDraft";

function sameOptions(a: Inquiry, b: Inquiry) {
  return (
    a.isPublic &&
    b.isPublic &&
    a.productId === b.productId &&
    a.optionId === b.optionId
  );
}

const normalized = (question: string) =>
  question
    .normalize("NFC")
    .trim()
    .replace(/\s+/g, " ")
    .replace(/[?？]+$/, "");

export function InquiryList({
  scope,
  broadcastId,
}: {
  scope: Inbox;
  broadcastId?: number;
}) {
  const member = useMember();
  const session = useNotificationSession();
  const [reply, start] = useState<Inquiry>();
  const [sent, setSent] = useState<Inquiry>();
  const result = useInfiniteQuery({
    ...inquiriesQuery(scope, member?.id ?? 0, session.token, broadcastId),
    refetchInterval:
      broadcastId && scope === "waiting" && !reply ? 5000 : false,
    enabled: member !== undefined && !session.lost,
  });
  const board = typeof scope === "number";
  if (session.lost)
    return (
      <Notice onRetry={() => location.reload()}>
        로그인 정보가 바뀌었어요. 새로고침해 주세요.
      </Notice>
    );
  if (!result.data) {
    if (result.error)
      return (
        <Notice onRetry={result.refetch}>문의를 불러오지 못했어요.</Notice>
      );
    return <Notice>문의를 불러오는 중</Notice>;
  }
  const rows = result.data.pages.flatMap((p) => p.items);
  const visible = rows.filter((row): row is Inquiry => !row.hidden);
  const groups = new Map<string, number>();
  const keyOf = (row: Inquiry) =>
    JSON.stringify([row.productId, row.optionId, normalized(row.question)]);
  if (scope === "waiting")
    for (const row of visible)
      if (row.isPublic)
        groups.set(keyOf(row), (groups.get(keyOf(row)) ?? 0) + 1);
  if (scope === "waiting" && reply && member)
    return (
      <Answer
        key={member.id + "-" + reply.id}
        current={reply}
        rows={visible}
        refreshing={result.isFetching}
        reloadFailed={result.isRefetchError}
        seller={member.id}
        cancel={() => start(undefined)}
        done={(answer) => {
          setSent({ ...reply, answer });
          start(undefined);
        }}
      />
    );
  return (
    <>
      {sent && member && (
        <div className="mb-5 grid gap-2 border-b border-gray-200 pb-4">
          <p
            role="status"
            className="py-3 text-body-15 font-bold text-brand-600"
          >
            답변을 보냈어요.
          </p>
          <p className="font-bold wrap-anywhere">{sent.question}</p>
          <p className="whitespace-pre-wrap wrap-anywhere">{sent.answer}</p>
          <PublishQa
            row={sent}
            seller={member.id}
            dismiss={() => setSent(undefined)}
          />
        </div>
      )}
      {result.isRefetchError && (
        <Notice onRetry={result.refetch}>새 문의를 확인하지 못했어요.</Notice>
      )}
      {sent ? null : !rows.length ? (
        <Notice>
          {scope === "waiting"
            ? "답변을 기다리는 문의가 없어요."
            : scope === "answered"
              ? "아직 답변한 문의가 없어요."
              : "아직 등록된 문의가 없어요."}
        </Notice>
      ) : (
        <ul className="divide-y divide-gray-200 border-y border-gray-200">
          {rows.map((row, index) =>
            row.hidden ? (
              <li
                className="px-1 py-5 text-body-15 text-gray-500"
                key={"hidden" + index}
              >
                비공개 문의입니다.
              </li>
            ) : (
              <li key={row.id} className="min-w-0 py-2">
                {scope === "waiting" ? (
                  <div className="flex flex-wrap items-center justify-between gap-3 py-3">
                    <div className="min-w-0 flex-1 basis-64">
                      <Caption row={row} />
                      <p className="mt-2 font-bold whitespace-pre-wrap wrap-anywhere">
                        {row.question}
                      </p>
                      {row.isPublic && (groups.get(keyOf(row)) ?? 0) > 1 && (
                        <span className="text-caption-13 font-bold text-brand-600">
                          같은 질문 {groups.get(keyOf(row))}건
                        </span>
                      )}
                    </div>
                    <Button
                      tone="plain"
                      aria-label={row.question + " 답변하기"}
                      onClick={() => {
                        setSent(undefined);
                        start(row);
                      }}
                    >
                      답변하기
                    </Button>
                  </div>
                ) : (
                  <details className="group">
                    <summary
                      className={`flex min-h-11 cursor-pointer list-none items-center justify-between gap-3 rounded-lg py-3 ${FOCUS}`}
                    >
                      <span className="block min-w-0">
                        <Caption row={row} board={board} />
                        <span className="mt-1 block text-body-15 font-bold wrap-anywhere">
                          {row.question}
                        </span>
                      </span>
                      <NextIcon className="size-4 shrink-0 rotate-90 group-open:-rotate-90" />
                    </summary>
                    <Response row={row} />
                    {scope === "answered" && member && row.answer && (
                      <PublishQa row={row} seller={member.id} />
                    )}
                  </details>
                )}
              </li>
            ),
          )}
        </ul>
      )}
      {!sent && <MoreButton {...result} what="문의" />}
    </>
  );
}

export function Caption({
  row,
  board = false,
}: {
  row: Inquiry;
  board?: boolean;
}) {
  const option = optionName(row);
  return (
    <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-caption-13 text-gray-500">
      <span
        className={
          row.answer ? "font-bold text-brand-600" : "font-bold text-gray-900"
        }
      >
        {row.answer ? "답변 완료" : "답변 대기"}
      </span>
      {row.broadcastId && (
        <span className="font-bold text-brand-600">
          {row.source === "LIVE_CHAT" ? "채팅 질문" : "AI 전달 질문"}
        </span>
      )}
      <span>{row.isPublic ? "공개" : "비공개"}</span>
      <time dateTime={row.createdAt}>{koreanTime(row.createdAt)}</time>
      <span className="wrap-anywhere">
        {board ? option : withOption(row.productName, option)}
      </span>
    </span>
  );
}

export function Response({ row }: { row: Inquiry }) {
  return (
    <div className="mb-2 rounded-xl bg-gray-100 p-4 text-body-15">
      {row.answer && row.answeredAt ? (
        <>
          <div className="flex flex-wrap gap-x-3 text-caption-13">
            <strong>판매자 답변</strong>
            <time className="text-gray-500" dateTime={row.answeredAt}>
              {koreanTime(row.answeredAt)}
            </time>
          </div>
          <p className="mt-2 whitespace-pre-wrap wrap-anywhere">{row.answer}</p>
        </>
      ) : (
        "판매자가 아직 답변하지 않았어요."
      )}
    </div>
  );
}

function conflict(error: unknown) {
  return (
    error instanceof ApiError && (error.status === 404 || error.status === 409)
  );
}

function Answer({
  current,
  rows,
  refreshing,
  reloadFailed,
  seller,
  cancel,
  done,
}: {
  current: Inquiry;
  rows: Inquiry[];
  refreshing: boolean;
  reloadFailed: boolean;
  seller: number;
  cancel: () => void;
  done: (answer: string) => void;
}) {
  const queries = useQueryClient();
  const [text, write] = useState("");
  const [more, select] = useState<number[]>([]);
  const exact = (r: Inquiry) =>
    normalized(current.question) === normalized(r.question);
  const related = rows
    .filter((r) => r.id !== current.id && sameOptions(r, current))
    .sort((a, b) => Number(exact(b)) - Number(exact(a)));
  const refresh = () => queries.invalidateQueries({ queryKey: INQUIRIES });
  const send = useMutation({
    networkMode: "always",
    mutationFn: () =>
      noticeLost(
        queries,
        answerInquiries(seller, [current.id, ...more], text.trim()),
      ),
    onSuccess: async () => {
      await refresh();
      done(text.trim());
    },
    onError: async (error) => {
      if (conflict(error)) await refresh();
    },
  });
  const toLive =
    !!current.broadcastId ||
    related.some((row) => row.broadcastId && more.includes(row.id));
  const missing = more.some((id) => !related.some((row) => row.id === id));
  const reconfirm = missing || conflict(send.error);
  const blocked =
    !text.trim() || send.isPending || refreshing || reloadFailed || reconfirm;
  function leave() {
    if (
      !text.trim() ||
      window.confirm("작성한 답변을 지우고 목록으로 돌아갈까요?")
    )
      cancel();
  }
  if (!rows.some((r) => r.id === current.id) && !send.isPending)
    return (
      <div className="grid gap-4">
        <p role="alert" className="text-body-15">
          더 이상 답변 대기 중인 문의가 아니에요. 작성한 답변은 전송되지
          않았어요.
        </p>
        {text && (
          <Field label="작성하던 답변">
            <textarea
              readOnly
              rows={4}
              className={INPUT + " py-3"}
              value={text}
            />
          </Field>
        )}
        <Button tone="plain" onClick={leave}>
          대기 목록으로 돌아가기
        </Button>
      </div>
    );
  const actions = (
    <>
      <button
        type="button"
        className={`min-h-11 min-w-11 text-body-14 font-bold text-gray-500 hover:underline ${FOCUS}`}
        onClick={leave}
      >
        취소
      </button>
      <Button type="submit" className="px-4!" disabled={blocked}>
        {send.isPending
          ? "보내는 중"
          : more.length && !missing
            ? more.length + 1 + "건에 답변 보내기"
            : "답변 보내기"}
      </Button>
    </>
  );
  return (
    <form
      className="grid gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (!blocked) send.mutate();
      }}
    >
      <div>
        <p className="text-body-14 wrap-anywhere text-gray-500">
          <span className="mr-2 font-bold text-gray-900">
            {current.broadcastId
              ? current.source === "LIVE_CHAT"
                ? "채팅 질문"
                : "AI 전달 질문"
              : current.isPublic
                ? "공개 문의"
                : "비공개 문의"}
          </span>
          {withOption(current.productName, optionName(current))}
        </p>
        <h2 className="mt-2 text-heading-20 font-bold wrap-anywhere">
          {current.question}
        </h2>
      </div>
      <fieldset disabled={send.isPending} className="grid min-w-0 gap-3">
        <textarea
          aria-label="판매자 답변"
          aria-describedby="reply-hint"
          placeholder="답변을 입력하세요"
          className={INPUT + " py-3"}
          rows={4}
          value={text}
          required
          maxLength={500}
          onChange={(e) => write(e.target.value)}
        />
        <p id="reply-hint" className="text-body-14 break-keep text-gray-500">
          {toLive
            ? "방송 중이면 질문과 답변이 실시간 채팅에 공개돼요."
            : current.isPublic
              ? "상품 문의를 보는 누구나 읽을 수 있어요."
              : "이 문의를 보낸 사람에게만 답해요."}
        </p>
        {!!related.length && (
          <details className="group border-y border-gray-200">
            <summary
              className={`flex min-h-11 cursor-pointer list-none items-center gap-2 text-body-14 font-bold ${FOCUS}`}
            >
              함께 답할 문의 {related.length}건
              {more.length > 0 && (
                <span className="text-brand-600">{more.length}건 선택</span>
              )}
              <NextIcon className="ml-auto size-4 shrink-0 rotate-90 group-open:-rotate-90" />
            </summary>
            <p className="py-1 text-caption-13 text-gray-500">
              같은 상품과 옵션에서 같은 답을 보낼 공개 문의만 골라 주세요.
            </p>
            {related.map((row) => (
              <label
                key={row.id}
                className="flex min-h-11 cursor-pointer items-center gap-3 text-body-15 wrap-anywhere"
              >
                <input
                  type="checkbox"
                  className="size-5 shrink-0"
                  checked={more.includes(row.id)}
                  disabled={more.length >= 29 && !more.includes(row.id)}
                  onChange={(e) =>
                    select(
                      e.target.checked
                        ? [...more, row.id]
                        : more.filter((i) => i !== row.id),
                    )
                  }
                />
                <span>
                  {row.broadcastId && (
                    <span className="mr-2 text-caption-13 font-bold text-brand-600">
                      방송 {row.broadcastId} ·{" "}
                      {row.source === "LIVE_CHAT"
                        ? "채팅 질문"
                        : "AI 전달 질문"}
                    </span>
                  )}
                  {exact(row) && (
                    <span className="mr-2 text-caption-13 font-bold text-brand-600">
                      같은 질문
                    </span>
                  )}
                  {row.question}
                </span>
              </label>
            ))}
          </details>
        )}
        {reloadFailed ? (
          <Notice onRetry={refresh}>
            대기 중인 문의를 다시 확인해 주세요.
          </Notice>
        ) : reconfirm ? (
          <div role="alert" className="grid gap-2 text-body-15">
            <p>
              답변 대기 목록이 바뀌었어요. 작성한 내용은 그대로 두고 함께 답할
              문의를 다시 골라 주세요.
            </p>
            <Button
              tone="plain"
              disabled={refreshing}
              onClick={() => {
                select([]);
                send.reset();
              }}
            >
              선택 초기화하고 다시 확인
            </Button>
          </div>
        ) : (
          send.error && <FieldError>{send.error.message}</FieldError>
        )}
        <div className="flex flex-wrap items-center justify-end gap-2">
          {current.isPublic &&
          current.broadcastId &&
          !reconfirm &&
          !reloadFailed &&
          !send.isPending ? (
            <VoiceDraft
              seller={seller}
              inquiry={current.id}
              apply={write}
              written={!!text.trim()}
              actions={actions}
            />
          ) : (
            actions
          )}
        </div>
      </fieldset>
    </form>
  );
}
