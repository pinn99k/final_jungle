import { useQuery } from "@tanstack/react-query";
import { useId, useRef, useState } from "react";
import { replayPointQuery } from "../api/queries";
import { elapsed } from "../ui/format";
import { CloseIcon, PlayIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { ReportVideo } from "./ReportVideo";

type Selection = { id: number; atMs: number };

export function ReportScene({ id, atMs }: Selection) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const [opened, setOpened] = useState<number | null>(null);
  return (
    <>
      <Button
        tone="plain"
        aria-haspopup="dialog"
        className="gap-2"
        onClick={() => {
          setOpened(atMs);
          dialog.current?.showModal();
        }}
      >
        <PlayIcon className="size-4 text-brand-600" />
        <span className="tabular-nums">{elapsed(atMs)}</span>이 시각 장면 보기
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby={title}
        onClose={() => setOpened(null)}
        onClick={(e) => {
          if (e.target === e.currentTarget) e.currentTarget.close();
        }}
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-xl bg-white text-gray-900 shadow-float backdrop:bg-gray-900/35"
      >
        <div className="p-4 sm:p-6">
          <div className="mb-3 flex items-center justify-between gap-2">
            <h3 id={title} className="text-heading-20 font-bold tabular-nums">
              {elapsed(opened ?? atMs)} 장면 다시보기
            </h3>
            <button
              type="button"
              aria-label="다시보기 닫기"
              className={`grid size-11 shrink-0 place-items-center rounded-xl hover:bg-gray-100 ${FOCUS}`}
              onClick={() => dialog.current?.close()}
            >
              <CloseIcon className="size-5" />
            </button>
          </div>
          <Scene id={id} atMs={opened} />
        </div>
      </dialog>
    </>
  );
}

function Scene({ id, atMs }: { id: number; atMs: number | null }) {
  const { data, error, refetch, isFetching } = useQuery(
    replayPointQuery(id, atMs),
  );
  if (atMs === null) return null;
  if (isFetching) return <p role="status">이 시각의 녹화를 찾고 있어요.</p>;
  if (error) {
    const unavailable = error.code === "INVALID_STATE";
    const missing =
      error.code === "NOT_FOUND" || error.code === "VALIDATION_ERROR";
    return (
      <div className="grid justify-items-start gap-4 text-body-15 break-keep">
        <p role="status">
          {unavailable
            ? "이 방송은 다시보기를 볼 수 없어요."
            : missing
              ? "이 시각에는 녹화가 없어요. 그래프에서 다른 시각을 골라 주세요."
              : error.code === "SCENE_NOT_READY"
                ? "이 시각의 녹화를 준비하고 있어요. 잠시 후 다시 시도해 주세요."
                : "녹화를 불러오지 못했어요. 잠시 후 다시 시도해 주세요."}
        </p>
        {!unavailable && !missing && (
          <Button tone="plain" onClick={() => void refetch()}>
            다시 시도
          </Button>
        )}
      </div>
    );
  }
  if (!data) return null;
  return (
    <ReportVideo
      url={data.url}
      positionMs={data.positionMs}
      onRetry={() => void refetch()}
    />
  );
}
