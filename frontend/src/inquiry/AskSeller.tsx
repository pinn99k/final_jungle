import { useId, useLayoutEffect, useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../api/client";
import { sendInquiry } from "../api/inquiries";
import type { ProductDetail } from "../api/products";
import { INQUIRIES, noticeLost } from "../api/queries";
import { useMember } from "../auth/member";
import { LoginLink } from "../auth/LoginLink";
import { useNotificationSession } from "../notification/useNotificationSession";
import { optionName } from "../products/optionChoice";
import {
  SHEET,
  SHEET_BESIDE_VIDEO,
  SHEET_BODY,
  SHEET_SCROLL,
  SheetHeader,
} from "../products/SheetHeader";
import { Field, FieldError } from "../ui/Field";
import { INPUT, CHOICE } from "../ui/input";
import { Button, Notice } from "../ui/parts";

type Product = Pick<
  ProductDetail,
  "id" | "name" | "companyNickname" | "options"
>;

export function AskSeller({
  product,
  initialQuestion = "",
  live = false,
  broadcastId,
  primary = false,
  onSent,
}: {
  product: Product;
  initialQuestion?: string;
  live?: boolean;
  broadcastId?: number;
  primary?: boolean;
  onSent?: () => void;
}) {
  const [open, setOpen] = useState(false);
  const member = useMember();
  const session = useNotificationSession();
  if (member && member.role !== "BUYER") return null;
  return (
    <>
      <Button
        tone={primary ? "primary" : "plain"}
        className="w-full"
        onClick={() => setOpen(true)}
      >
        판매자에게 문의하기
      </Button>
      {open && (
        <Compose
          key={product.id + "-" + (member?.id ?? 0)}
          product={product}
          initialQuestion={initialQuestion}
          buyer={session.lost ? null : member?.id}
          live={live}
          broadcastId={broadcastId}
          close={(sent) => {
            setOpen(false);
            if (sent) onSent?.();
          }}
        />
      )}
    </>
  );
}

function Compose({
  product,
  initialQuestion,
  buyer,
  live,
  broadcastId,
  close,
}: {
  product: Product;
  initialQuestion: string;
  buyer: number | null | undefined;
  live: boolean;
  broadcastId?: number;
  close: (sent: boolean) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const [question, setQuestion] = useState(initialQuestion);
  const [option, setOption] = useState("");
  const [isPublic, publish] = useState(false);
  const [requestId] = useState(() => crypto.randomUUID());
  const queries = useQueryClient();
  const send = useMutation({
    networkMode: "always",
    mutationFn: (id: number) =>
      noticeLost(
        queries,
        sendInquiry(id, product.id, {
          question: question.trim(),
          optionId: option ? Number(option) : null,
          isPublic,
          ...(isPublic && broadcastId ? { broadcastId } : {}),
          requestId,
        }),
      ),
    onSuccess: () => {
      void queries.invalidateQueries({ queryKey: INQUIRIES });
    },
  });
  useLayoutEffect(() => {
    const el = dialog.current!;
    el.showModal();
    return () => el.close();
  }, []);
  function cancel() {
    if (send.isPending) return;
    if (
      !send.isSuccess &&
      question.trim() &&
      question !== initialQuestion &&
      !window.confirm("작성한 내용을 지우고 닫을까요?")
    )
      return;
    close(send.isSuccess);
  }
  const choices = product.options.filter((o) => optionName(o));
  return (
    <dialog
      ref={dialog}
      aria-labelledby={title}
      className={`${SHEET} md:max-w-lg ${live ? SHEET_BESIDE_VIDEO : ""}`}
      onClick={(e) => {
        if (e.target === e.currentTarget) cancel();
      }}
      onCancel={(e) => {
        e.preventDefault();
        cancel();
      }}
    >
      <div className={SHEET_BODY}>
        <SheetHeader
          title="판매자에게 문의하기"
          id={title}
          onClose={cancel}
          busy={send.isPending}
        />
        {!buyer ? (
          <Notice
            action={
              buyer === null ? (
                <Button onClick={() => location.reload()}>새로고침</Button>
              ) : (
                <LoginLink />
              )
            }
          >
            {buyer === null
              ? "로그인 정보를 다시 확인해 주세요."
              : "로그인하면 판매자에게 문의할 수 있어요."}
          </Notice>
        ) : send.isSuccess ? (
          <Notice action={<Button onClick={cancel}>닫기</Button>}>
            {isPublic ? "공개" : "비공개"} 문의를 보냈어요. 판매자가 답하면
            알림으로 알려 드려요.
          </Notice>
        ) : (
          <form
            className="flex min-h-0 flex-col"
            onSubmit={(e) => {
              e.preventDefault();
              if (!send.isPending) send.mutate(buyer);
            }}
          >
            <div className={SHEET_SCROLL}>
              <fieldset
                disabled={send.isPending}
                className="grid min-w-0 gap-5"
              >
                <div className="wrap-anywhere">
                  <p className="text-caption-13 text-gray-500">
                    {product.companyNickname}
                  </p>
                  <strong>{product.name}</strong>
                </div>
                {choices.length > 0 && (
                  <Field label="상품 옵션" optional>
                    <select
                      value={option}
                      onChange={(e) => setOption(e.target.value)}
                      className={INPUT}
                    >
                      <option value="">상품 전체</option>
                      {choices.map((o) => (
                        <option key={o.id} value={o.id}>
                          {optionName(o)}
                        </option>
                      ))}
                    </select>
                  </Field>
                )}
                <Field
                  label="문의 내용"
                  hint="개인정보나 주문 번호는 적지 마세요."
                >
                  <textarea
                    rows={3}
                    className={INPUT + " py-3"}
                    required
                    maxLength={200}
                    value={question}
                    onChange={(e) => setQuestion(e.target.value)}
                    placeholder="상품에 대해 궁금한 점을 적어 주세요."
                  />
                </Field>
                <fieldset>
                  <legend className="text-body-15 font-bold">공개 범위</legend>
                  <div className="mt-2 flex gap-2">
                    {[false, true].map((v) => (
                      <label
                        className={CHOICE + " flex-1 justify-center"}
                        key={String(v)}
                      >
                        <input
                          type="radio"
                          name="visibility"
                          checked={v === isPublic}
                          onChange={() => publish(v)}
                          className="sr-only"
                        />
                        {v ? "공개" : "비공개"}
                      </label>
                    ))}
                  </div>
                  <p
                    className="mt-2 text-body-14 break-keep text-gray-500"
                    aria-live="polite"
                  >
                    {isPublic
                      ? broadcastId
                        ? "판매자가 방송 중에 답하면 질문과 답변이 방송 채팅에 공개돼요."
                        : "보내는 즉시 누구나 질문과 판매자의 답을 볼 수 있어요."
                      : "나와 이 상품의 판매자만 질문과 답을 볼 수 있어요."}
                  </p>
                </fieldset>
              </fieldset>
              {send.error && (
                <FieldError>
                  {broadcastId &&
                  isPublic &&
                  send.error instanceof ApiError &&
                  send.error.code === "NOT_FOUND"
                    ? "이 방송에서는 더 이상 질문을 받지 않아요. 비공개로 판매자에게 보낼 수 있어요."
                    : send.error.message}
                </FieldError>
              )}
            </div>
            <div className="shrink-0 px-4 pt-2 md:px-6">
              <Button
                type="submit"
                className="w-full"
                disabled={send.isPending}
              >
                {send.isPending
                  ? "보내는 중"
                  : isPublic
                    ? "공개로 보내기"
                    : "비공개로 보내기"}
              </Button>
            </div>
          </form>
        )}
      </div>
    </dialog>
  );
}
