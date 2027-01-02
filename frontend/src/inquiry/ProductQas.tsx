import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";
import {
  deleteQa,
  editQa,
  publishQa,
  type Inquiry,
  type OfficialQa,
} from "../api/inquiries";
import type { ProductDetail } from "../api/products";
import { noticeLost, officialQasQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { Field, FieldError } from "../ui/Field";
import { koreanFullDate as qaDate } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { Button, FOCUS } from "../ui/parts";

type Source = { row: Inquiry; qa?: never } | { qa: OfficialQa; row?: never };
type FormProps = Source & {
  seller: number;
  productId: number;
  close: (saved: boolean) => void;
};

function QaForm({ row, qa, seller, productId, close }: FormProps) {
  const queries = useQueryClient();
  // 비공개 문의를 그대로 복사해 공개하지 않도록 빈칸에서 시작한다.
  const initial = qa ?? (row?.isPublic ? row : null);
  const [question, ask] = useState(initial?.question ?? "");
  const [answer, write] = useState(initial?.answer ?? "");
  const [confirmed, confirm] = useState(false);
  const save = useMutation({
    networkMode: "always",
    mutationFn: () => {
      const draft = {
        question: question.trim(),
        answer: answer.trim(),
        confirmed,
      };
      return noticeLost(
        queries,
        qa
          ? editQa(seller, productId, qa, draft)
          : publishQa(seller, row.id, draft),
      );
    },
    onSuccess: async () => {
      await queries.invalidateQueries(officialQasQuery(productId));
      close(true);
    },
  });
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        if (confirmed && !save.isPending) save.mutate();
      }}
      onChange={(event) => {
        if (event.target instanceof HTMLTextAreaElement) confirm(false);
      }}
      className="py-4"
    >
      <fieldset className="grid min-w-0 gap-4" disabled={save.isPending}>
        <div>
          <h3 className="font-bold">공식 Q&A {qa ? "수정" : "등록"}</h3>
          <p className="mt-1 text-body-14 break-keep text-gray-500">
            이 상품을 보는 누구나 읽고 AI도 답변에 활용해요.{" "}
            {row && !row.isPublic
              ? "개인 사정을 빼고 질문과 답을 새로 작성해 주세요."
              : ""}
          </p>
        </div>
        <Field label="공개할 질문">
          <textarea
            required
            className={INPUT + " py-3"}
            rows={2}
            maxLength={200}
            value={question}
            onChange={(e) => ask(e.target.value)}
          />
        </Field>
        <Field label="공개할 답변">
          <textarea
            required
            className={INPUT + " py-3"}
            rows={4}
            maxLength={500}
            value={answer}
            onChange={(e) => write(e.target.value)}
          />
        </Field>
        <label className="flex min-h-11 cursor-pointer items-center gap-3 text-body-15 break-keep">
          <input
            required
            type="checkbox"
            checked={confirmed}
            onChange={(e) => confirm(e.target.checked)}
            className="size-5 shrink-0"
          />
          개인정보를 제외하고 공개할 내용을 확인했어요.
        </label>
        {save.error && <FieldError>{save.error.message}</FieldError>}
        <div className="flex flex-wrap justify-end gap-2">
          <Button tone="plain" onClick={() => close(false)}>
            취소
          </Button>
          <Button type="submit" disabled={!confirmed || save.isPending}>
            {save.isPending
              ? "저장하는 중"
              : qa
                ? "수정하기"
                : "공식 Q&A로 공개하기"}
          </Button>
        </div>
      </fieldset>
    </form>
  );
}

export function PublishQa({
  row,
  seller,
  dismiss,
  inStudio = false,
}: {
  row: Inquiry;
  seller: number;
  dismiss?: () => void;
  inStudio?: boolean;
}) {
  const [open, show] = useState(false);
  const [saved, mark] = useState(false);
  if (open)
    return (
      <QaForm
        row={row}
        seller={seller}
        productId={row.productId}
        close={(done) => {
          show(false);
          mark(done);
        }}
      />
    );
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 py-2">
      {saved ? (
        <p role="status" className="text-body-14 font-bold">
          공식 Q&A에 등록했어요.
        </p>
      ) : (
        <Button tone="plain" onClick={() => show(true)}>
          공식 Q&A에 등록
        </Button>
      )}
      {!inStudio && (saved || !dismiss) && (
        <Link
          className={`inline-flex min-h-11 items-center text-body-14 font-bold text-brand-600 underline underline-offset-4 ${FOCUS}`}
          to={`/products/${row.productId}#official-qa`}
        >
          상품에서 관리하기
        </Link>
      )}
      {dismiss && (
        <button
          type="button"
          onClick={dismiss}
          className={`min-h-11 text-body-14 font-bold text-gray-500 hover:underline ${FOCUS}`}
        >
          목록으로
        </button>
      )}
    </div>
  );
}

function Manage({
  qa,
  seller,
  productId,
}: {
  qa: OfficialQa;
  seller: number;
  productId: number;
}) {
  const queries = useQueryClient();
  const [editing, edit] = useState(false);
  const del = useMutation({
    networkMode: "always",
    mutationFn: () => noticeLost(queries, deleteQa(seller, productId, qa)),
    onSuccess: () => queries.invalidateQueries(officialQasQuery(productId)),
  });
  if (editing)
    return (
      <QaForm
        qa={qa}
        seller={seller}
        productId={productId}
        close={() => edit(false)}
      />
    );
  return (
    <>
      <div className="flex flex-wrap gap-2">
        <Button
          disabled={del.isPending}
          tone="plain"
          onClick={() => edit(true)}
        >
          수정
        </Button>
        <Button
          tone="plain"
          disabled={del.isPending}
          onClick={() => {
            if (
              window.confirm(
                "공식 Q&A에서 삭제할까요? 다음 AI 질문부터 사용하지 않아요. 이전 문의의 답은 그대로 남아요.",
              )
            )
              del.mutate();
          }}
        >
          {del.isPending ? "삭제하는 중" : "삭제"}
        </Button>
      </div>
      {del.error && <FieldError>{del.error.message}</FieldError>}
    </>
  );
}

export function ProductQas({ product }: { product: ProductDetail }) {
  const member = useMember();
  const session = useNotificationSession();
  const { data, error, refetch } = useQuery(officialQasQuery(product.id));
  const seller =
    member?.role === "COMPANY" &&
    member.id === product.companyId &&
    !session.lost
      ? member.id
      : null;
  if (!data && error)
    return (
      <Button tone="plain" className="mb-4" onClick={() => refetch()}>
        공식 Q&A 다시 불러오기
      </Button>
    );
  if (!data?.length) return null;
  return (
    <div className="mb-6 scroll-mt-36" id="official-qa">
      <h2 className="mb-2 text-heading-20 font-extrabold">
        상품 Q&A{" "}
        <span className="ml-1 text-body-15 font-bold text-gray-500">
          {data.length}
        </span>
      </h2>
      {data.map((qa) => (
        <details key={qa.id} className="group border-b border-gray-200">
          <summary
            className={`flex min-h-11 cursor-pointer list-none items-center gap-3 rounded-xl py-3 text-body-15 font-bold ${FOCUS}`}
          >
            <span aria-hidden className="text-brand-600">
              Q
            </span>
            <span className="grow wrap-anywhere">{qa.question}</span>
            <NextIcon className="size-4 shrink-0 rotate-90 group-open:-rotate-90" />
          </summary>
          <div className="grid gap-3 pb-4 pl-6">
            <p className="text-body-15 whitespace-pre-wrap wrap-anywhere">
              {qa.answer}
            </p>
            <span className="text-caption-13 text-gray-500">
              판매자 확인 · {qaDate(qa.updatedAt)}
            </span>
            {seller && (
              <Manage
                key={qa.revision}
                qa={qa}
                seller={seller}
                productId={product.id}
              />
            )}
          </div>
        </details>
      ))}
    </div>
  );
}
