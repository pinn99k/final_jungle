import { useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useRef, useState } from "react";
import {
  type BroadcastNotice,
  type BroadcastStatus,
  postNotice,
} from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { broadcastQuery } from "../api/queries";
import { laterNotice } from "../broadcast/useNotice";
import { useTabMemory } from "../ui/tabMemory";
import { NoticePhrases } from "./NoticePhrases";
import { NoticeIcon } from "../ui/icons";
import { Button } from "../ui/parts";

const MAX_LENGTH = 100;

const PLACEHOLDER: Record<BroadcastStatus, string> = {
  SCHEDULED: "방송 중에 작성 가능",
  LIVE: "공지 쓰기",
  ENDED: "공지 작성 종료",
};

type Props = {
  id: number;
  status: BroadcastStatus;
  /** 지금 붙어 있는 공지. */
  notice: BroadcastNotice | null;
};

/** 진행하는 사람이 공지를 쓰는 칸. 방송이 켜지고 끝나도 아래의 상품이 움직이지 않게 높이가 늘 같다. */
export function NoticeForm(props: Props) {
  const { enabled } = useTabMemory("notices");
  return <NoticeEditor key={String(enabled)} {...props} />;
}

function NoticeEditor({ id, status, notice }: Props) {
  const input = useRef<HTMLInputElement>(null);
  const queries = useQueryClient();
  const [body, setBody] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const live = status === "LIVE";
  const ready = live && !busy && body.trim() !== "";

  const onSubmit = (event: FormEvent) => {
    event.preventDefault();
    if (!ready || event.currentTarget.querySelector("dialog[open]")) return;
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
      className="stage-notice grid gap-1 border-b border-gray-200 px-4 pb-2 lg:grid-cols-[minmax(0,2fr)_minmax(0,1fr)] lg:items-center lg:gap-4 lg:pb-3"
    >
      <div className="relative flex min-w-0 items-center gap-2">
        <NoticeIcon className="pointer-events-none absolute left-3 size-5 text-gray-500 max-[360px]:hidden" />
        <input
          ref={input}
          aria-label="공지 쓰기"
          placeholder={PLACEHOLDER[status]}
          autoComplete="off"
          maxLength={MAX_LENGTH}
          value={body}
          disabled={!live}
          readOnly={busy}
          onChange={(event) => setBody(event.target.value)}
          className="min-h-11 min-w-0 flex-1 rounded-xl border border-gray-300 bg-white pr-3 pl-10 text-base max-[360px]:pl-3 placeholder:text-gray-500 focus:border-brand-600 focus:outline-2 focus:-outline-offset-2 focus:outline-brand-600 disabled:bg-gray-50"
        />
        {live && (
          <NoticePhrases
            body={body}
            disabled={busy}
            maxLength={MAX_LENGTH}
            onSelect={(text) => {
              setBody(text);
              setError(undefined);
              input.current?.focus();
            }}
          />
        )}
        <Button
          type="submit"
          tone="plain"
          disabled={!ready}
          className="w-24 shrink-0 px-2! lg:w-28"
        >
          {busy ? "올리는 중" : "공지 올리기"}
        </Button>
      </div>
      {error ? (
        <p
          role="alert"
          title={error}
          className="min-w-0 truncate text-body-14 text-danger"
        >
          {error}
        </p>
      ) : (
        <p
          role="status"
          className="min-w-0 truncate text-body-14 text-gray-500"
          title={live && notice ? notice.body : undefined}
        >
          {live && notice ? (
            <>
              <b className="mr-2 text-brand-600">지금 공지</b>
              {notice.body}
            </>
          ) : status === "ENDED" ? (
            "방송이 끝나면 공지도 내려가요."
          ) : (
            "공지는 채팅 맨 위에 표시돼요."
          )}
        </p>
      )}
    </form>
  );
}
