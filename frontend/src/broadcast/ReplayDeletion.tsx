import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useId, useRef } from "react";
import { deleteReplay, type ReplayManagement } from "../api/broadcasts";
import {
  showcaseKey,
  broadcastQuery,
  endedBroadcastsQuery,
  myBroadcastsQuery,
  timelineQuery,
} from "../api/queries";
import { Button } from "../ui/parts";

export function ReplayDeletion({
  id,
  title,
  replay,
}: {
  id: number;
  title: string;
  replay: ReplayManagement;
}) {
  const client = useQueryClient();
  const dialog = useRef<HTMLDialogElement>(null);
  const heading = useId();
  const description = useId();
  const deletion = useMutation({
    mutationFn: () => deleteReplay(id),
    networkMode: "always",
    onSuccess: () => {
      dialog.current?.close();
      void client.invalidateQueries({ queryKey: showcaseKey });
      for (const query of [
        myBroadcastsQuery,
        endedBroadcastsQuery,
        broadcastQuery(id),
        timelineQuery(id, "ENDED"),
      ]) {
        void client.invalidateQueries({ queryKey: query.queryKey });
      }
    },
  });

  if (replay === "DELETED" || deletion.isSuccess) {
    return (
      <span
        role="status"
        className="inline-flex min-h-11 items-center text-body-14 font-semibold text-gray-500"
      >
        다시보기 삭제됨
      </span>
    );
  }
  if (replay !== "DELETABLE") return null;

  const busy = deletion.isPending;
  const error = deletion.error;
  return (
    <>
      <Button
        tone="plain"
        className="shrink-0 px-3! text-body-14!"
        aria-label={title + " 다시보기 삭제"}
        aria-haspopup="dialog"
        onClick={() => {
          deletion.reset();
          dialog.current?.showModal();
        }}
      >
        다시보기 삭제
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby={heading}
        aria-describedby={description}
        onCancel={(event) => {
          if (busy) event.preventDefault();
        }}
        onClick={({ target, currentTarget }) => {
          if (!busy && target === currentTarget) currentTarget.close();
        }}
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-gray-900 shadow-float backdrop:bg-gray-900/35"
      >
        <div className="p-6 text-left">
          <h2 id={heading} className="text-heading-20 font-extrabold">
            다시보기를 삭제할까요?
          </h2>
          <div
            id={description}
            className="mt-3 space-y-2 text-body-15 leading-relaxed break-keep wrap-anywhere"
          >
            <p className="font-bold">{title}</p>
            <p>
              삭제하면 누구도 살구에서 이 방송을 다시 볼 수 없어요. 되돌릴 수
              없으며 주문과 리포트는 그대로 남아요.
            </p>
            <p className="text-body-14 text-gray-500">
              녹화 원본은 기존 7일 보관 기간이 끝나면 삭제돼요. 이미 받은 영상
              조각은 재생될 수 있어요.
            </p>
          </div>
          {error && (
            <p
              role="alert"
              className="mt-3 text-body-14 font-semibold break-keep text-danger"
            >
              {error.code === "UNAUTHORIZED" ||
              error.code === "FORBIDDEN" ||
              error.code === "NOT_FOUND"
                ? "이 다시보기를 삭제할 수 없어요. 로그인한 계정을 확인해 주세요."
                : error.code === "INVALID_STATE"
                  ? "삭제할 수 있는 다시보기가 없어요. 목록을 새로고침해 주세요."
                  : "삭제를 확인하지 못했어요. 다시 시도해 주세요."}
            </p>
          )}
          <div className="mt-6 flex justify-end gap-2 max-sm:[&>button]:grow">
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => dialog.current?.close()}
            >
              취소
            </Button>
            <Button
              tone="danger"
              className="min-w-24"
              disabled={busy}
              onClick={() => deletion.mutate()}
            >
              {busy ? "삭제 중" : "삭제하기"}
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
}
