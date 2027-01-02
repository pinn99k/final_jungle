import { useInfiniteQuery } from "@tanstack/react-query";
import { useId, useLayoutEffect, useRef, useState } from "react";
import { Link } from "react-router";
import type { BroadcastStatus } from "../api/broadcasts";
import type { Chat } from "../api/chats";
import { inquiriesQuery } from "../api/queries";
import { type Live, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { useNotificationSession } from "../notification/useNotificationSession";
import {
  SHEET,
  SHEET_BODY,
  SHEET_SCROLL,
  SheetHeader,
} from "../products/SheetHeader";
import { FOCUS, Notice } from "../ui/parts";
import { InquiryList } from "./InquiryList";

type Studio = {
  seller: number;
  broadcastId: number;
  status: BroadcastStatus;
  live: Live;
};

/** 방송 화면은 송출과 채팅을 유지하고 같은 문의함의 방송별 대기 목록을 먼저 연다. */
export function StudioInquiries({ seller, broadcastId, status, live }: Studio) {
  const session = useNotificationSession();
  const [open, show] = useState(false);
  const watch = status === "LIVE" && !session.lost && !open;
  const query = inquiriesQuery("waiting", seller, session.token, broadcastId);
  const pending = useInfiniteQuery({
    ...query,
    enabled: watch,
    // 개인 AI에서 공개로 전달한 질문은 판매자가 답하기 전까지 채팅에 오지 않는다.
    refetchInterval: watch ? 5000 : false,
  });
  useReadAgain(live, query.queryKey);
  function refresh() {
    if (watch) void pending.refetch({ cancelRefetch: false });
  }
  useNews<{ chats: Chat[] }>(live, "CHAT_MESSAGES", ({ chats }) => {
    if (chats.some((chat) => chat.questionProductId)) refresh();
  });
  useNews(live, "LIVE_QUESTION_ANSWERED", refresh);
  const pages = !session.lost && !pending.isError && pending.data?.pages;
  const count = pages
    ? pages.reduce((sum, page) => sum + page.items.length, 0)
    : 0;
  const amount = count + (pending.hasNextPage ? "+" : "");
  return (
    <>
      <button
        type="button"
        aria-haspopup="dialog"
        aria-label={count ? `라이브 Q&A, 답변 대기 ${amount}건` : "라이브 Q&A"}
        onClick={() => show(true)}
        className={`inline-flex min-h-11 min-w-11 shrink-0 items-center justify-center gap-1.5 rounded-lg px-2 text-body-14 font-bold hover:bg-gray-100 ${count ? "text-brand-600" : "text-gray-900"} ${FOCUS}`}
      >
        Q&A
        {count > 0 && (
          <span className="rounded-md bg-brand-50 px-1.5 py-0.5 text-caption-13 tabular-nums">
            {amount}
          </span>
        )}
      </button>
      {open && (
        <InboxSheet
          broadcastId={broadcastId}
          status={status}
          close={() => show(false)}
        />
      )}
    </>
  );
}

function InboxSheet({
  broadcastId,
  status,
  close,
}: Pick<Studio, "broadcastId" | "status"> & { close: () => void }) {
  const [all, setAll] = useState(false);
  const session = useNotificationSession();
  const ref = useRef<HTMLDialogElement>(null);
  const title = useId();
  useLayoutEffect(() => {
    const el = ref.current!;
    el.showModal();
    return () => el.close();
  }, []);
  function dismiss() {
    const box = ref.current!;
    if (box.querySelector("form fieldset:disabled")) return;
    const hasDraft = Array.from(box.querySelectorAll("textarea")).some(
      (field) => field.value.trim(),
    );
    if (hasDraft && !window.confirm("작성한 내용을 지우고 질문창을 닫을까요?"))
      return;
    close();
  }
  return (
    <dialog
      ref={ref}
      aria-labelledby={title}
      onCancel={(e) => {
        e.preventDefault();
        dismiss();
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) dismiss();
      }}
      className={`${SHEET} studio-inbox md:max-w-lg`}
    >
      <div
        className={`${SHEET_BODY} h-[max(24rem,58dvh)] wide:h-full wide:max-h-none`}
      >
        <SheetHeader
          id={title}
          title={all ? "상품 문의함" : "라이브 Q&A"}
          onClose={dismiss}
        />
        <div className={`${SHEET_SCROLL} pt-0!`}>
          {session.lost ? (
            <Notice>
              계정이 바뀌어 문의를 닫았어요. 다시 로그인해 주세요.
            </Notice>
          ) : (
            <SellerInbox
              key={String(all)}
              broadcastId={all ? undefined : broadcastId}
              switchScope={() => setAll(!all)}
              endedBroadcast={status === "ENDED" ? broadcastId : undefined}
            />
          )}
        </div>
      </div>
    </dialog>
  );
}

export function SellerInbox({
  broadcastId,
  switchScope,
  endedBroadcast,
}: {
  broadcastId?: number;
  switchScope?: () => void;
  endedBroadcast?: number;
}) {
  const [answered, toggle] = useState(false);
  const link = `inline-flex min-h-11 items-center text-body-14 font-semibold text-brand-600 hover:underline underline-offset-4 ${FOCUS}`;
  return (
    <div className="group/inbox">
      <div
        className={`flex flex-wrap items-center justify-between gap-x-2 border-b border-gray-200 ${answered ? "group-has-[details[open]_form]/inbox:hidden" : "group-has-[form]/inbox:hidden"}`}
      >
        <div className="flex gap-4">
          {[false, true].map((v) => (
            <button
              type="button"
              key={String(v)}
              className={`min-h-12 border-b-2 px-1 text-body-15 font-bold ${v === answered ? "border-gray-900 text-gray-900" : "border-transparent text-gray-500 hover:text-gray-900"} ${FOCUS}`}
              aria-pressed={v === answered}
              onClick={() => toggle(v)}
            >
              {v ? "답변 완료" : "답변 대기"}
            </button>
          ))}
        </div>
        {switchScope ? (
          <button type="button" className={link} onClick={switchScope}>
            {broadcastId ? "모든 상품 문의" : "라이브 Q&A"}
          </button>
        ) : (
          broadcastId && (
            <Link to="/seller/inquiries" className={link}>
              모든 상품 문의 보기
            </Link>
          )
        )}
      </div>
      <InquiryList
        key={String(broadcastId) + "-" + String(answered)}
        broadcastId={broadcastId}
        scope={answered ? "answered" : "waiting"}
        inStudio={!!switchScope}
        endedBroadcast={endedBroadcast}
      />
    </div>
  );
}
