import { useRef, useState } from "react";
import { useTabMemory } from "../ui/tabMemory";
import { CloseIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";

type Props = {
  body: string;
  onSelect: (value: string) => void;
  disabled: boolean;
  maxLength: number;
};

export function NoticePhrases({ body, onSelect, disabled, maxLength }: Props) {
  const { entries, save, enabled } = useTabMemory("notices");
  const dialog = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const [draft, setDraft] = useState("");
  const [editing, setEditing] = useState<string>();
  const value = draft.trim();
  const duplicate = entries.includes(value);
  const reset = (text = "", original?: string) => {
    setDraft(text);
    setEditing(original);
  };
  return (
    <>
      <Button
        className="shrink-0 px-2! text-body-14!"
        tone="plain"
        disabled={disabled || !enabled}
        aria-label="자주 쓰는 공지"
        aria-haspopup="dialog"
        title="자주 쓰는 공지"
        onClick={() => {
          reset(body);
          dialog.current?.showModal();
        }}
      >
        문구
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby="phrases-title"
        className="m-auto max-h-[85dvh] w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white p-0 text-gray-900 shadow-float backdrop:bg-gray-900/35"
        onClick={(event) => {
          if (event.target === event.currentTarget) event.currentTarget.close();
        }}
        onClose={() => reset()}
      >
        <div className="p-5">
          <div className="flex items-center justify-between gap-2">
            <h2 id="phrases-title" className="text-heading-20 font-extrabold">
              자주 쓰는 공지
            </h2>
            <button
              type="button"
              className={
                "grid size-11 place-items-center rounded-xl hover:bg-gray-100 " +
                FOCUS
              }
              aria-label="문구 창 닫기"
              onClick={() => dialog.current?.close()}
            >
              <CloseIcon />
            </button>
          </div>
          <p className="mb-4 text-body-14 break-keep text-gray-500">
            이 탭에서만 기억해요. 문구를 고른 뒤 공지 올리기를 눌러 주세요.
          </p>
          <div className="flex gap-2">
            <input
              ref={input}
              className="min-h-11 min-w-0 grow rounded-xl border border-gray-300 px-3 text-base outline-brand-600"
              placeholder="저장할 문구"
              aria-label="저장할 문구"
              autoComplete="off"
              maxLength={maxLength}
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === "Enter" && !event.nativeEvent.isComposing)
                  event.preventDefault();
              }}
            />
            <Button
              className="shrink-0 px-3!"
              disabled={!value || duplicate}
              onClick={() => {
                save(
                  editing
                    ? entries.map((item) => (item === editing ? value : item))
                    : [value, ...entries],
                );
                reset();
                input.current?.focus();
              }}
            >
              {editing ? "수정 저장" : "문구 저장"}
            </Button>
          </div>
          {duplicate && value !== editing && (
            <p role="status" className="mt-1 text-caption-13 text-gray-500">
              이미 저장한 문구예요.
            </p>
          )}
          {editing && (
            <button
              type="button"
              className={
                "min-h-11 rounded-lg px-1 text-body-14 font-bold text-gray-500 " +
                FOCUS
              }
              onClick={() => reset()}
            >
              수정 취소
            </button>
          )}
          <ul
            aria-label="저장한 문구"
            className="mt-3 divide-y divide-gray-100"
          >
            {entries.map((item) => (
              <li key={item} className="flex items-center gap-1 py-2">
                <button
                  type="button"
                  className={
                    "min-h-11 min-w-0 grow rounded-lg px-2 text-left text-body-15 font-semibold break-keep wrap-anywhere hover:bg-brand-50 " +
                    FOCUS
                  }
                  onClick={() => {
                    dialog.current?.close();
                    onSelect(item);
                  }}
                >
                  {item}
                </button>
                <button
                  type="button"
                  className={
                    "min-h-11 min-w-11 shrink-0 rounded-xl text-body-14 font-medium text-brand-600 hover:bg-brand-50 " +
                    FOCUS
                  }
                  aria-label={item + " 수정"}
                  onClick={() => {
                    reset(item, item);
                    input.current?.focus();
                  }}
                >
                  수정
                </button>
                <button
                  type="button"
                  className={
                    "min-h-11 min-w-11 shrink-0 rounded-xl text-body-14 text-gray-500 hover:bg-gray-100 " +
                    FOCUS
                  }
                  aria-label={item + " 삭제"}
                  onClick={() => {
                    save(entries.filter((v) => v !== item));
                    if (editing === item) reset();
                  }}
                >
                  삭제
                </button>
              </li>
            ))}
          </ul>
          {!entries.length && (
            <p className="py-3 text-center text-body-14 text-gray-500">
              저장한 문구가 없어요.
            </p>
          )}
        </div>
      </dialog>
    </>
  );
}
