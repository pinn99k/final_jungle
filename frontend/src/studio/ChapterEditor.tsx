import { useQueryClient } from "@tanstack/react-query";
import {
  type ReactNode,
  useId,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import type { BroadcastProduct } from "../api/broadcasts";
import { ApiError } from "../api/client";
import { broadcastQuery, chaptersQuery, timelineQuery } from "../api/queries";
import { type Chapter, removeChapter, saveChapter } from "../api/chapters";
import { elapsed } from "../ui/format";
import { CloseIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import type { Introduce } from "./useIntroduce";

export function TimelineDialog({
  title,
  busy,
  close,
  children,
}: {
  title: string;
  busy: boolean;
  close: () => void;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const label = useId();
  useLayoutEffect(() => {
    const dialog = ref.current!;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return (
    <dialog
      ref={ref}
      aria-labelledby={label}
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) close();
      }}
      className="timeline-dialog m-auto max-h-[90dvh] w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-body-15 text-gray-900 shadow-float backdrop:bg-black/45"
    >
      <div className="sticky top-0 z-10 flex items-center justify-between gap-3 bg-white pt-3 pr-2 pb-1 pl-5">
        <h2 id={label} className="text-heading-20 font-extrabold">
          {title}
        </h2>
        <button
          className={`grid size-11 shrink-0 place-items-center rounded-xl hover:bg-gray-100 ${FOCUS}`}
          aria-label="닫기"
          disabled={busy}
          onClick={close}
        >
          <CloseIcon className="size-5" />
        </button>
      </div>
      <div className="px-5 pb-5">{children}</div>
    </dialog>
  );
}

export type Selection =
  | { original: Chapter }
  | { item: BroadcastProduct; eventId: number; revision: string };

export function ChapterEditor({
  id,
  selection,
  state,
  topics,
  recordingRevision,
  close,
  saved,
}: {
  id: number;
  selection: Selection;
  state: Introduce;
  topics: string[];
  recordingRevision?: string;
  close: () => void;
  saved: (message: string) => void;
}) {
  const client = useQueryClient();
  const productField = useId();
  const topicField = useId();
  const original = "original" in selection ? selection.original : undefined;
  const [topic, setTopic] = useState(original?.topic ?? "");
  const [productId, setProductId] = useState(original?.productId);
  const [deleting, setDeleting] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const recordingChanged =
    "item" in selection && selection.revision !== recordingRevision;
  const changed =
    "item" in selection &&
    (recordingChanged ||
      state.current?.eventId !== selection.eventId ||
      state.introducing?.id !== selection.item.id);

  async function submit(value: string) {
    if (busy || changed) return;
    setBusy(true);
    setError("");
    try {
      if ("item" in selection) {
        await saveChapter(id, {
          productId: selection.item.id,
          topic: value,
          eventId: selection.eventId,
          revision: selection.revision,
        });
      } else if (deleting) {
        await removeChapter(id, selection.original);
      } else {
        await saveChapter(id, {
          productId: productId!,
          topic: value,
          original: selection.original,
        });
      }
      saved(
        deleting
          ? "기록을 삭제했어요."
          : original
            ? "기록을 수정했어요."
            : `${value} 주제를 추가했어요.`,
      );
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "INVALID_STATE") {
        void client.invalidateQueries(broadcastQuery(id));
        setError("상품이나 기록이 바뀌었어요. 닫고 다시 선택해 주세요.");
      } else {
        setError("저장 여부를 확인하지 못했어요. 목차를 다시 확인해 주세요.");
      }
    } finally {
      void client.invalidateQueries(chaptersQuery(id));
      void client.invalidateQueries(timelineQuery(id, "LIVE"));
      setBusy(false);
    }
  }

  return (
    <TimelineDialog
      title={
        deleting
          ? "이 기록을 삭제할까요?"
          : original
            ? "목차 수정"
            : "주제 추가"
      }
      busy={busy}
      close={close}
    >
      {error && (
        <p role="alert" className="mb-3 text-danger">
          {error}
        </p>
      )}
      {"item" in selection ? (
        <>
          <p className="font-bold wrap-anywhere">{selection.item.name}</p>
          {changed ? (
            <p role="alert" className="mt-1 text-danger">
              {recordingChanged
                ? "기록 설정이 바뀌었어요. 닫고 다시 확인해 주세요."
                : "소개 상품이 바뀌었어요. 닫고 다시 선택해 주세요."}
            </p>
          ) : (
            <p className="mt-1 text-body-14 text-gray-500">
              주제를 누른 시각이 목차에 기록돼요.
            </p>
          )}
          <div className="mt-4 grid grid-cols-2 gap-2 min-[460px]:grid-cols-3">
            {topics.map((name) => (
              <Button
                tone="plain"
                key={name}
                className="px-1! text-body-14!"
                disabled={busy || changed}
                onClick={() => submit(name)}
              >
                {name}
              </Button>
            ))}
          </div>
        </>
      ) : deleting ? (
        <>
          <p className="font-bold wrap-anywhere">
            {elapsed(selection.original.offsetMs)} ·{" "}
            {
              state.products.find((p) => p.id === selection.original.productId)
                ?.name
            }{" "}
            · {selection.original.topic}
          </p>
          <p className="mt-2 text-body-14 text-gray-500">
            삭제한 목차는 복구할 수 없어요. 판매 내역과 현재 소개 상품은 그대로
            유지돼요.
          </p>
          <div className="mt-5 flex justify-end gap-2">
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => setDeleting(false)}
            >
              취소
            </Button>
            <Button tone="danger" disabled={busy} onClick={() => submit(topic)}>
              삭제하기
            </Button>
          </div>
        </>
      ) : (
        <>
          <p className="mb-4 text-body-14 text-gray-500">
            {elapsed(selection.original.offsetMs)} 기록만 바뀌어요. 현재 소개
            상품은 그대로예요.
          </p>
          <label htmlFor={productField} className="block font-bold">
            상품
          </label>
          <select
            id={productField}
            className={`mt-1 block min-h-11 w-full rounded-xl border border-gray-300 px-3 text-title-16 font-medium ${FOCUS}`}
            disabled={busy}
            value={productId}
            onChange={(e) => setProductId(Number(e.target.value))}
          >
            {state.products.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </select>
          <label htmlFor={topicField} className="mt-3 block font-bold">
            주제
          </label>
          <select
            id={topicField}
            className={`mt-1 block min-h-11 w-full rounded-xl border border-gray-300 px-3 text-title-16 font-medium ${FOCUS}`}
            disabled={busy}
            value={topic}
            onChange={(e) => setTopic(e.target.value)}
          >
            {["상품 소개", "소개 시작"].includes(selection.original.topic) && (
              <option>{selection.original.topic}</option>
            )}
            {topics.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
          <div className="mt-5 flex items-center justify-between gap-3">
            <button
              className={`min-h-11 min-w-11 px-2 font-bold text-danger hover:underline ${FOCUS}`}
              disabled={busy}
              onClick={() => setDeleting(true)}
            >
              삭제
            </button>
            <Button
              disabled={
                busy ||
                (topic === selection.original.topic &&
                  productId === selection.original.productId)
              }
              onClick={() => submit(topic)}
            >
              수정 저장
            </Button>
          </div>
        </>
      )}
    </TimelineDialog>
  );
}
