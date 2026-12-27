import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import { postNotice } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery } from "../api/queries";
import { laterNotice } from "../broadcast/useNotice";
import { Button } from "../ui/parts";

const MAX_LENGTH = 100;

/** 진행하는 사람이 공지를 쓰는 칸. 올린 공지는 채팅 맨 위의 NoticeBar가 보여 준다. */
export function NoticeForm({ id }: { id: number }) {
  const queries = useQueryClient();
  const [body, setBody] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const ready = !busy && body.trim() !== "";

  const onSubmit = (event: FormEvent) => {
    event.preventDefault();
    if (!ready) return;
    setBusy(true);
    setError(undefined);
    postNotice(id, body)
      .then(
        (notice) => {
          setBody("");
          // 실시간 연결이 끊겨 소식을 못 받아도 올린 사람에게는 바로 보인다.
          queries.setQueryData(
            broadcastQuery(id).queryKey,
            (before) =>
              before && {
                ...before,
                notice: laterNotice(before.notice, notice),
              },
          );
        },
        (failure: ApiError) => setError(failure.message),
      )
      .finally(() => setBusy(false));
  };

  return (
    <form
      onSubmit={onSubmit}
      className="flex shrink-0 flex-wrap gap-2 border-b border-dark-line p-3"
    >
      <input
        aria-label="공지 쓰기"
        placeholder="모두에게 보일 공지"
        autoComplete="off"
        maxLength={MAX_LENGTH}
        value={body}
        readOnly={busy}
        onChange={(event) => setBody(event.target.value)}
        className="min-h-11 min-w-0 flex-1 border border-dark-line bg-dark-panel px-3 text-base placeholder:text-dark-muted"
      />
      <Button type="submit" tone="plain" disabled={!ready}>
        공지 올리기
      </Button>
      {error && (
        <p role="alert" className="w-full text-body-14 text-dark-danger">
          {error}
        </p>
      )}
    </form>
  );
}
