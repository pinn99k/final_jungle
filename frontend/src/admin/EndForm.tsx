import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import { endByOperator } from "../api/admin";
import type { LiveBroadcast } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { endedBroadcastsKey, liveBroadcastsQuery } from "../api/queries";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";

type Props = {
  broadcast: LiveBroadcast;
  /** 닫을 때 알릴 말. 그만두면 없다. */
  onClose: (result?: string) => void;
};

/** 이유를 적고 방송을 끝내는 칸. */
export function EndForm({ broadcast: { id, title }, onClose }: Props) {
  const queries = useQueryClient();
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    // 앞에서 답을 받지 못했으면 그때 끝나고 이유도 저장됐을 수 있다.
    const retried = error !== undefined;
    setBusy(true);
    setError(undefined);
    endByOperator(id, note)
      .then(
        ({ endedNow, endReason }) =>
          onClose(
            endedNow
              ? `'${title}' 방송을 끝냈어요.`
              : retried && endReason === "OPERATOR"
                ? "이미 운영자가 끝낸 방송이에요. 어떤 이유가 저장됐는지 '끝난 방송'에서 확인해 주세요."
                : "이미 끝난 방송이에요. 적은 이유는 저장되지 않았어요.",
          ),
        (failure: ApiError) => {
          setError(failure.message);
          setBusy(false);
        },
      )
      // 답을 받지 못했어도 끝났을 수 있다.
      .finally(() => {
        queries.invalidateQueries(liveBroadcastsQuery);
        queries.invalidateQueries({ queryKey: endedBroadcastsKey });
      });
  };

  return (
    <form
      onSubmit={submit}
      aria-label="방송 끝내기"
      className="mb-6 rounded-xl border border-danger bg-white p-4 wrap-anywhere"
    >
      <b className="block text-title-16">{title}</b>
      <div className="mt-3">
        <Field
          label="끝내는 이유"
          hint={`쇼호스트와 기업에게 보여요. ${note.length}/200자`}
        >
          <textarea
            autoFocus
            required
            rows={3}
            maxLength={200}
            value={note}
            onChange={(event) => setNote(event.target.value)}
            className={`${INPUT} py-2`}
          />
        </Field>
      </div>
      <p className="my-3">정말 끝낼까요? 끝난 방송은 다시 켤 수 없어요.</p>
      {error && (
        <p role="alert" className="mb-3 text-danger">
          {error}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Button tone="plain" disabled={busy} onClick={() => onClose()}>
          그만두기
        </Button>
        <Button
          type="submit"
          tone="danger"
          disabled={busy || note.trim() === ""}
        >
          {busy ? "끝내는 중" : "방송 끝내기"}
        </Button>
      </div>
    </form>
  );
}
