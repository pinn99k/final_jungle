import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useId, useRef } from "react";
import { setReplayVisibility, type EndedBroadcast } from "../api/admin";
import { endedBroadcastsKey, noticeLost, refreshReplay } from "../api/queries";
import { Button } from "../ui/parts";

export function ReplayVisibilityButton({
  item,
  onSaved,
}: {
  item: EndedBroadcast;
  onSaved: (message: string) => void;
}) {
  const { id, title, replayHidden } = item;
  const client = useQueryClient();
  const dialog = useRef<HTMLDialogElement>(null);
  const heading = useId();
  const description = useId();
  const target = replayHidden ? "PUBLIC" : "PRIVATE";
  const label = replayHidden ? "재공개" : "비공개 전환";
  const change = useMutation({
    mutationFn: () => noticeLost(client, setReplayVisibility(id, target)),
    networkMode: "always",
    onSuccess: () => {
      dialog.current?.close();
      onSaved(
        `#${id} 다시보기를 ${replayHidden ? "다시 공개했어요." : "비공개로 전환했어요."}`,
      );
      refreshReplay(client, id, target);
    },
    onError: () => {
      void client.invalidateQueries({ queryKey: endedBroadcastsKey });
    },
  });
  const busy = change.isPending;
  const failure = change.error?.code;
  const unavailable = failure === "NOT_FOUND" || failure === "INVALID_STATE";
  const denied = failure === "UNAUTHORIZED" || failure === "FORBIDDEN";
  return (
    <>
      <Button
        tone="plain"
        className="min-w-24 px-3! text-body-14! whitespace-nowrap"
        aria-label={`${title} #${id} ${label}`}
        aria-haspopup="dialog"
        onClick={() => {
          change.reset();
          dialog.current?.showModal();
        }}
      >
        {label}
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby={heading}
        aria-describedby={description}
        className="m-auto w-[calc(100%-2rem)] max-w-110 rounded-2xl bg-white text-left text-gray-900 shadow-float backdrop:bg-gray-900/35"
        onCancel={(event) => {
          if (busy) event.preventDefault();
        }}
        onClick={({ target, currentTarget }) => {
          if (!busy && target === currentTarget) currentTarget.close();
        }}
      >
        <div className="p-6 break-keep wrap-anywhere">
          <h2 id={heading} className="text-heading-20 font-extrabold">
            {replayHidden
              ? "이 방송을 다시 공개할까요?"
              : "다시보기를 비공개로 전환할까요?"}
          </h2>
          <div
            id={description}
            className="mt-4 space-y-3 text-body-15 leading-relaxed"
          >
            <p className="font-bold">
              <span className="mr-1 text-gray-500">#{id}</span> {title}
            </p>
            <p>
              {replayHidden
                ? "홈과 상품, 프로필의 다시보기 목록에 다시 표시돼요. 비회원도 전체 영상과 상품별 장면을 볼 수 있어요."
                : "다시보기 목록에서 사라지고 운영자만 볼 수 있어요. 진행자와 시청자는 기존 링크로도 새로 재생할 수 없어요."}
            </p>
            <p className="text-body-14 text-gray-500">
              {replayHidden
                ? "기존 보관 기간은 연장되지 않아요."
                : "방송 종료 후 7일 안에 다시 공개할 수 있어요. 이미 받은 영상 조각은 재생될 수 있어요."}
            </p>
          </div>
          {failure && (
            <p
              role="alert"
              className="mt-3 text-body-14 font-semibold text-danger"
            >
              {denied
                ? "운영자 계정으로 다시 로그인해 주세요."
                : unavailable
                  ? "이미 삭제됐거나 공개 기간이 지난 방송이에요."
                  : "변경을 확인하지 못했어요. 다시 시도해 주세요."}
            </p>
          )}
          <div className="mt-6 flex justify-end gap-2 max-sm:[&>button]:grow">
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => dialog.current?.close()}
            >
              {denied || unavailable ? "닫기" : "취소"}
            </Button>
            {!denied && !unavailable && (
              <Button disabled={busy} onClick={() => change.mutate()}>
                {busy
                  ? "변경 중"
                  : replayHidden
                    ? "다시 공개하기"
                    : "비공개로 전환"}
              </Button>
            )}
          </div>
        </div>
      </dialog>
    </>
  );
}
