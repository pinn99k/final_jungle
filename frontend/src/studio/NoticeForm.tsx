import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import {
  type BroadcastNotice,
  type BroadcastStatus,
  postNotice,
} from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery } from "../api/queries";
import { laterNotice } from "../broadcast/useNotice";
import { Button } from "../ui/parts";

const MAX_LENGTH = 100;

const PLACEHOLDER: Record<BroadcastStatus, string> = {
  SCHEDULED: "방송을 켜면 공지를 올릴 수 있어요",
  LIVE: "모두에게 보일 공지",
  ENDED: "방송이 끝났어요",
};

type Props = {
  id: number;
  status: BroadcastStatus;
  /** 지금 붙어 있는 공지. */
  notice: BroadcastNotice | null;
};

/** 진행하는 사람이 공지를 쓰는 칸. 방송이 켜지고 끝나도 아래의 상품이 움직이지 않게 높이가 늘 같다. */
export function NoticeForm({ id, status, notice }: Props) {
  const queries = useQueryClient();
  const [body, setBody] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const live = status === "LIVE";
  const ready = live && !busy && body.trim() !== "";

  const onSubmit = (event: FormEvent) => {
    event.preventDefault();
    if (!ready) return;
    setBusy(true);
    setError(undefined);
    postNotice(id, body)
      .then(
        (posted) => {
          setBody("");
          // 실시간 연결이 끊겨 소식을 못 받아도 올린 사람에게는 바로 보인다.
          queries.setQueryData(
            broadcastQuery(id).queryKey,
            (before) =>
              before && {
                ...before,
                notice: laterNotice(before.notice, posted),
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
      aria-label="공지"
      className="grid gap-1 border-b border-dark-line px-4 py-2 wide:grid-cols-[2fr_1fr] wide:items-center wide:gap-3"
    >
      <div className="flex min-w-0 gap-2">
        <input
          aria-label="공지 쓰기"
          placeholder={PLACEHOLDER[status]}
          autoComplete="off"
          maxLength={MAX_LENGTH}
          value={body}
          disabled={!live}
          readOnly={busy}
          onChange={(event) => setBody(event.target.value)}
          className="min-h-11 min-w-0 flex-1 rounded-lg border border-dark-line bg-dark-panel px-3 text-base placeholder:text-dark-muted"
        />
        <Button type="submit" tone="plain" disabled={!ready}>
          공지 올리기
        </Button>
      </div>
      {error ? (
        <p
          role="alert"
          className="min-w-0 truncate text-body-14 text-dark-danger"
        >
          {error}
        </p>
      ) : (
        <p
          role="status"
          className="min-w-0 truncate text-body-14 text-dark-muted"
        >
          {live && notice
            ? `지금 공지: ${notice.body}`
            : "지금 붙어 있는 공지가 없어요"}
        </p>
      )}
    </form>
  );
}
