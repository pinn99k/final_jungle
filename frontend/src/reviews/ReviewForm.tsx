import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type BroadcastReview, reviewBroadcast } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { myBroadcastsQuery, reviewQuery } from "../api/queries";
import { ConfirmButton } from "../ui/ConfirmButton";
import { Field, FieldError } from "../ui/Field";
import { StarFilledIcon } from "../ui/icons";
import { INPUT } from "../ui/input";

/** 서버의 말이 그대로는 이 화면에 맞지 않는 것. */
const FAILURES: Record<string, string> = {
  NETWORK:
    "답을 받지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요. 두 번 남지는 않아요.",
  UNAUTHORIZED: "로그인이 풀려 평가를 남기지 못했어요. 다시 로그인해 주세요.",
  FORBIDDEN:
    "로그인한 계정이 바뀌어 평가를 남기지 않았어요. 새로고침하고 계정을 확인해 주세요.",
  NOT_FOUND:
    "로그인한 계정이 바뀌어 평가를 남기지 않았어요. 새로고침하고 계정을 확인해 주세요.",
};

/** 별을 고르기 전에는 별만 보인다. 리포트를 보러 온 사람을 긴 칸으로 막지 않는다. */
export function ReviewForm({ id }: { id: number }) {
  const queries = useQueryClient();
  const [stars, setStars] = useState(0);
  const [message, setMessage] = useState("");
  const review = useMutation<BroadcastReview, ApiError>({
    mutationFn: () => reviewBroadcast(id, stars, message),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: (reviewed) => {
      queries.setQueryData(reviewQuery(id).queryKey, reviewed);
      queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
    },
    onError: ({ code }) => {
      // 다른 창에서 먼저 남겼다. 남은 평가를 보여 준다.
      if (code === "ALREADY_REVIEWED") {
        queries.invalidateQueries({ queryKey: reviewQuery(id).queryKey });
      }
    },
  });
  return (
    <div className="grid gap-3">
      <fieldset disabled={review.isPending}>
        <legend className="text-body-15 text-gray-500">
          방송은 어땠나요? 진행한 쇼호스트만 볼 수 있어요.
        </legend>
        <div className="mt-1 -ml-2 flex items-center">
          {[1, 2, 3, 4, 5].map((each) => (
            <label
              key={each}
              className="grid size-11 cursor-pointer place-items-center rounded-lg has-focus-visible:outline-2 has-focus-visible:-outline-offset-2 has-focus-visible:outline-gray-900"
            >
              <input
                type="radio"
                name={`stars-${id}`}
                value={each}
                checked={stars === each}
                onChange={() => setStars(each)}
                aria-label={`${each}점`}
                className="sr-only"
              />
              <StarFilledIcon
                className={`size-8 ${each <= stars ? "text-brand-600" : "text-gray-300"}`}
              />
            </label>
          ))}
          {stars > 0 && (
            <b className="ml-2 text-title-16 tabular-nums" aria-hidden>
              {stars}점
            </b>
          )}
        </div>
      </fieldset>
      {stars > 0 && (
        <>
          <Field label="한마디" optional>
            <textarea
              rows={3}
              maxLength={500}
              value={message}
              onChange={(event) => setMessage(event.target.value)}
              className={`${INPUT} py-3`}
            />
          </Field>
          <ConfirmButton
            isBusy={review.isPending}
            busyLabel="남기는 중"
            title={`별점 ${stars}점을 남길까요?`}
            about="쇼호스트가 바로 볼 수 있어요. 남긴 뒤에는 고치거나 지울 수 없어요."
            cancel="더 고칠게요"
            confirm="남기기"
            onConfirm={() => review.mutate()}
          >
            평가 남기기
          </ConfirmButton>
        </>
      )}
      {review.error && (
        <FieldError>
          {FAILURES[review.error.code] ?? review.error.message}
        </FieldError>
      )}
    </div>
  );
}
