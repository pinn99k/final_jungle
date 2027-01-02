import {
  useInfiniteQuery,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import { useLayoutEffect, useRef, useState } from "react";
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
  inStudio = false,
  endedBroadcast,
}: {
  scope: Inbox;
  broadcastId?: number;
  inStudio?: boolean;
  endedBroadcast?: number;
}) {
  const member = useMember();
  const session = useNotificationSession();
  const [reply, start] = useState<Inquiry>();
  const [sent, setSent] = useState<Inquiry>();
  const result = useInfiniteQuery({
    ...inquiriesQuery(scope, member?.id ?? 0, session.token, broadcastId),
    refetchInterval:
      broadcastId &&
      broadcastId !== endedBroadcast &&
      scope === "waiting" &&
      !reply
        ? 5000
        : false,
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
        endedBroadcast={endedBroadcast}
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
        <div className="grid gap-1 border-b border-gray-200 py-4">
          <p role="status" className="text-body-14 font-bold text-brand-600">
            답변을 보냈어요.
          </p>
          <p className="mt-1 font-bold wrap-anywhere">{sent.question}</p>
          <p className="text-body-15 whitespace-pre-wrap wrap-anywhere">
            {sent.answer}
          </p>
          <PublishQa
            row={sent}
            seller={member.id}
            inStudio={inStudio}
            dismiss={() => setSent(undefined)}
          />
        </div>
      )}
      {result.isRefetchError && (
        <Notice onRetry={result.refetch}>새 문의를 확인하지 못했어요.</Notice>
      )}
      {sent && (!inStudio || !rows.length) ? null : !rows.length ? (
        <Notice>
          {scope === "waiting"
            ? "답변을 기다리는 문의가 없어요."
            : scope === "answered"
              ? "아직 답변한 문의가 없어요."
              : "아직 등록된 문의가 없어요."}
        </Notice>
      ) : (
        <ul
          className={`divide-y divide-gray-200 border-b border-gray-200 ${sent ? "group-has-[form]/inbox:hidden" : ""}`}
        >
          {rows.map((row, index) =>
            row.hidden ? (
              <li
                className="px-1 py-5 text-body-15 text-gray-500"
                key={"hidden" + index}
              >
                비공개 문의입니다.
              </li>
            ) : (
              <li key={row.id} className="min-w-0">
                {scope === "waiting" ? (
                  <button
                    type="button"
                    aria-label={row.question + " 답변하기"}
                    className={`group flex w-full min-w-0 cursor-pointer items-center justify-between gap-3 py-4 text-left hover:bg-gray-50 ${FOCUS}`}
                    onClick={() => {
                      setSent(undefined);
                      start(row);
                    }}
                  >
                    <span className="min-w-0 flex-1">
                      <Caption row={row} waiting />
                      <span className="mt-1 block text-body-15 font-bold leading-relaxed whitespace-pre-wrap wrap-anywhere">
                        {row.question}
                      </span>
                      {row.isPublic && (groups.get(keyOf(row)) ?? 0) > 1 && (
                        <span className="text-caption-13 font-bold text-brand-600">
                          같은 질문 {groups.get(keyOf(row))}건
                        </span>
                      )}
                    </span>
                    <span className="inline-flex shrink-0 items-center gap-1 text-body-14 font-semibold text-brand-600 group-hover:underline">
                      답변 <NextIcon className="size-4" />
                    </span>
                  </button>
                ) : (
                  <details className="group">
                    <summary
                      className={`flex min-h-11 cursor-pointer list-none items-center justify-between gap-3 rounded-lg py-4 ${FOCUS}`}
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
                      <PublishQa
                        row={row}
                        seller={member.id}
                        inStudio={inStudio}
                      />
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
  waiting = false,
}: {
  row: Inquiry;
  board?: boolean;
  waiting?: boolean;
}) {
  const option = optionName(row);
  return (
    <span className="flex flex-wrap items-center gap-x-2 gap-y-1 text-caption-13 text-gray-500">
      {!waiting && (
        <span
          className={
            row.answer ? "font-bold text-brand-600" : "font-bold text-gray-900"
          }
        >
          {row.answer ? "답변 완료" : "답변 대기"}
        </span>
      )}
      {row.broadcastId && (
        <span className="font-bold text-brand-600">
          {row.source === "LIVE_CHAT" ? "채팅 질문" : "AI 전달 질문"}
        </span>
      )}
      <span>{row.isPublic ? "공개" : "비공개"}</span>
      <time dateTime={row.createdAt}>{koreanTime(row.createdAt)}</time>
      <span className="min-w-0 basis-full wrap-anywhere empty:hidden">
        {board ? option : withOption(row.productName, option)}
      </span>
    </span>
  );
}

export function Response({ row }: { row: Inquiry }) {
  return (
    <div className="mb-4 bg-gray-50 px-4 py-3 text-body-15 leading-relaxed">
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
  endedBroadcast,
  rows,
  refreshing,
  reloadFailed,
  seller,
  cancel,
  done,
}: {
  current: Inquiry;
  endedBroadcast?: number;
  rows: Inquiry[];
  refreshing: boolean;
  reloadFailed: boolean;
  seller: number;
  cancel: () => void;
  done: (answer: string) => void;
}) {
  const queries = useQueryClient();
  const heading = useRef<HTMLHeadingElement>(null);
  useLayoutEffect(() => {
    heading.current?.focus({ preventScroll: true });
  }, []);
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
    (!!current.broadcastId && current.broadcastId !== endedBroadcast) ||
    related.some(
      (row) =>
        row.broadcastId &&
        row.broadcastId !== endedBroadcast &&
        more.includes(row.id),
    );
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
      className="grid min-w-0 gap-4 pt-4"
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
        <h2
          ref={heading}
          tabIndex={-1}
          className="mt-1 text-title-16 font-bold leading-relaxed whitespace-pre-wrap wrap-anywhere outline-none md:text-heading-20"
        >
          {current.question}
        </h2>
      </div>
      <fieldset disabled={send.isPending} className="grid min-w-0 gap-2">
        <div className="flex items-center justify-between gap-2">
          <label htmlFor="seller-reply" className="text-body-14 font-bold">
            판매자 답변
          </label>
          <span className="text-caption-13 text-gray-500 tabular-nums">
            {text.length} / 500
          </span>
        </div>
        <textarea
          id="seller-reply"
          aria-describedby="reply-hint"
          placeholder="답변을 입력하세요"
          className={INPUT + " mt-0! resize-y py-3"}
          rows={3}
          value={text}
          required
          maxLength={500}
          onChange={(e) => write(e.target.value)}
        />
        <p id="reply-hint" className="text-body-14 break-keep text-gray-500">
          {toLive
            ? "방송 중이면 질문과 답변이 실시간 채팅에 공개돼요."
            : current.broadcastId
              ? "방송이 끝났어요. 질문한 분이 내 상품 문의에서 답을 받아요."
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
          current.broadcastId !== endedBroadcast &&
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
