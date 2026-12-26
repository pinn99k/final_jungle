import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import { endByOperator } from "../api/admin";
import type { LiveBroadcast } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { endedBroadcastsQuery, liveBroadcastsQuery } from "../api/queries";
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
    setBusy(true);
    setError(undefined);
    endByOperator(id, note)
      .then(
        ({ endedNow }) =>
          onClose(
            endedNow
              ? `'${title}' 방송을 끝냈어요.`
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
        queries.invalidateQueries(endedBroadcastsQuery);
      });
  };

  return (
    <form
      onSubmit={submit}
      aria-label="방송 끝내기"
      className="mb-6 rounded-lg border border-red-700 bg-white p-4 wrap-anywhere"
    >
      <b className="block">{title}</b>
      <label className="mt-3 block text-sm font-medium">
        끝내는 이유
        <textarea
          autoFocus
          rows={3}
          maxLength={200}
          value={note}
          onChange={(event) => setNote(event.target.value)}
          className={`${INPUT} py-2`}
        />
      </label>
      <p className="mt-1 text-sm text-neutral-600">
        쇼호스트와 기업에게 보여요. {note.length}/200자
      </p>
      <p className="my-3">정말 끝낼까요? 끝난 방송은 다시 켤 수 없어요.</p>
      {error && (
        <p role="alert" className="mb-3 text-red-700">
          {error}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={busy || note.trim() === ""}>
          끝내기
        </Button>
        <Button tone="plain" disabled={busy} onClick={() => onClose()}>
          그만두기
        </Button>
      </div>
    </form>
  );
}
