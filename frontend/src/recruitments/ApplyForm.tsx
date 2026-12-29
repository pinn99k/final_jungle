import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import type { ApiError } from "../api/client";
import { RECRUITMENTS_KEY, recruitmentQuery } from "../api/queries";
import { applyTo, type Recruitment } from "../api/recruitments";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { ConfirmButton } from "./ConfirmButton";

/** 서버의 말이 그대로는 이 화면에 맞지 않는 것. */
const FAILURES: Record<string, string> = {
  NETWORK:
    "답을 받지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요. 두 번 지원되지는 않아요.",
  RECRUITMENT_CLOSED: "그사이 모집이 마감돼 지원하지 못했어요.",
};

/** 아직 지원하지 않은 쇼호스트에게 보인다. 보는 사이 마감되면 칸은 사라지고 까닭만 남는다. */
export function ApplyForm({ id, open }: Pick<Recruitment, "id" | "open">) {
  const queries = useQueryClient();
  const [message, setMessage] = useState("");
  const apply = useMutation<Recruitment, ApiError>({
    mutationFn: () => applyTo(id, message),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: (applied) =>
      queries.setQueryData(recruitmentQuery(id).queryKey, applied),
    // 실패했어도 그사이 마감됐거나 다른 창에서 이미 지원했을 수 있다.
    onSettled: () => {
      queries.invalidateQueries({ queryKey: RECRUITMENTS_KEY });
    },
  });
  return (
    <>
      {open && (
        <>
          <Field
            label="한마디"
            optional
            hint="해 본 방송이나 하고 싶은 말을 적어 주세요. 기업만 볼 수 있어요."
          >
            <textarea
              rows={4}
              maxLength={500}
              value={message}
              onChange={(event) => setMessage(event.target.value)}
              className={`${INPUT} py-3`}
            />
          </Field>
          <ConfirmButton
            isBusy={apply.isPending}
            busyLabel="지원하는 중"
            title="이 방송에 지원할까요?"
            about="지원한 뒤에는 취소하거나 한마디를 고칠 수 없어요."
            cancel="더 볼게요"
            confirm="지원하기"
            onConfirm={() => apply.mutate()}
          >
            지원하기
          </ConfirmButton>
        </>
      )}
      {apply.error && (
        <FieldError>
          {FAILURES[apply.error.code] ?? apply.error.message}
        </FieldError>
      )}
    </>
  );
}
