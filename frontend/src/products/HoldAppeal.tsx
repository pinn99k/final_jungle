import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { appealHold, holdCategories, type Submission } from "../api/products";
import {
  myProductsQuery,
  noticeLost,
  PRODUCT_REVIEWS_KEY,
} from "../api/queries";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { PhotosField } from "./PhotosField";

export function HoldAppeal({
  item,
  companyId,
}: {
  item: Omit<Submission, "submissionId">;
  companyId: number;
}) {
  const [open, setOpen] = useState(false);
  const status = item.holdAppealStatus;
  return (
    <div className="grid min-w-0 gap-2 py-1 text-body-14">
      <p className="whitespace-pre-wrap">
        <strong>
          중지 사유 · {item.category ? holdCategories[item.category] : "미분류"}
        </strong>
        <br />
        {item.reason}
      </p>
      {item.status === "HELD" && (
        <p className="text-gray-500">
          운영자가 다시 승인할 때까지 비공개예요. 새 주문은 받지 않고 기존
          주문은 유지돼요.
        </p>
      )}
      {status ? (
        <div
          role="status"
          className="rounded-lg bg-gray-50 px-4 py-3 whitespace-pre-wrap"
        >
          <strong>
            {
              {
                PENDING: "이의제기 접수 · 재심사 중",
                KEPT:
                  item.status === "APPROVED"
                    ? "이전 재심사 · 판매 중지 유지"
                    : "재심사 결과 · 판매 중지 유지",
                RESTORED: "재심사 결과 · 판매 재개",
              }[status]
            }
          </strong>
          {item.holdAppealReason && (
            <p className="mt-1">{item.holdAppealReason}</p>
          )}
        </div>
      ) : (
        item.status === "HELD" &&
        item.holdActionId &&
        (open ? (
          <AppealForm
            companyId={companyId}
            actionId={item.holdActionId}
            cancel={() => setOpen(false)}
          />
        ) : (
          <Button
            className="justify-self-start"
            tone="plain"
            onClick={() => setOpen(true)}
          >
            이의제기
          </Button>
        ))
      )}
    </div>
  );
}

function AppealForm({
  companyId,
  actionId,
  cancel,
}: {
  companyId: number;
  actionId: number;
  cancel: () => void;
}) {
  const queries = useQueryClient();
  const [text, setText] = useState("");
  const [photos, setPhotos] = useState<Blob[]>([]);
  const [shrinking, setShrinking] = useState(false);
  const send = useMutation({
    mutationFn: () =>
      noticeLost(queries, appealHold(companyId, actionId, text.trim(), photos)),
    networkMode: "always",
    onSettled: () =>
      Promise.all([
        queries.invalidateQueries({ queryKey: PRODUCT_REVIEWS_KEY }),
        queries.invalidateQueries({ queryKey: myProductsQuery.queryKey }),
      ]),
  });
  if (send.isSuccess)
    return (
      <p role="status">이의제기를 접수했어요. 검수 결과를 새로고침해 주세요.</p>
    );
  return (
    <form
      className="grid min-w-0 gap-3 rounded-xl bg-gray-50 p-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (!send.isPending && !shrinking && text.trim()) send.mutate();
      }}
    >
      <fieldset disabled={send.isPending} className="grid min-w-0 gap-4">
        <Field
          label="판매 중지 이의제기 사유"
          hint="이번 중지 건에 한 번만 제출할 수 있어요. 기존 상품 정보와 사진은 그대로 유지돼요."
        >
          <textarea
            className={INPUT + " bg-white py-3"}
            value={text}
            onChange={(e) => setText(e.target.value)}
            required
            rows={4}
            maxLength={1000}
            placeholder="다시 확인할 내용을 적어 주세요. (최대 1,000자)"
          />
        </Field>
        <PhotosField
          evidence
          photos={photos}
          onChange={setPhotos}
          shrinking={shrinking}
          onShrinking={setShrinking}
        />
      </fieldset>
      {send.error && <FieldError>{send.error.message}</FieldError>}
      <div className="flex flex-wrap justify-end gap-2">
        <Button
          type="button"
          tone="plain"
          disabled={send.isPending}
          onClick={cancel}
        >
          취소
        </Button>
        <Button
          type="submit"
          disabled={send.isPending || shrinking || !text.trim()}
        >
          {send.isPending
            ? "접수 중"
            : shrinking
              ? "사진 줄이는 중"
              : "이의제기 제출하기"}
        </Button>
      </div>
    </form>
  );
}
