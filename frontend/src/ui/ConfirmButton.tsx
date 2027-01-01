import { type ComponentProps, type ReactNode, useId, useRef } from "react";
import { Button } from "./parts";

type Tone = ComponentProps<typeof Button>["tone"];

type Props = {
  tone?: Tone;
  /** 하는 중이면 누를 수 없고 busyLabel로 바뀐다. */
  isBusy: boolean;
  busyLabel: string;
  /** 아직 누를 수 없을 때. */
  disabled?: boolean;
  title: string;
  /** 되돌릴 수 없다는 것과 함께 일어나는 일. */
  about: ReactNode;
  cancel: string;
  confirm: string;
  confirmTone?: Tone;
  onConfirm: () => void;
  children: ReactNode;
};

/** 되돌릴 수 없는 일을 하는 버튼. 누르면 한 번 더 묻는다. */
export function ConfirmButton({
  tone,
  isBusy,
  busyLabel,
  disabled,
  title,
  about,
  cancel,
  confirm,
  confirmTone,
  onConfirm,
  children,
}: Props) {
  const titleId = useId();
  const dialog = useRef<HTMLDialogElement>(null);
  return (
    <>
      <Button
        tone={tone}
        disabled={isBusy || disabled}
        onClick={() => dialog.current?.showModal()}
        className="min-h-14"
      >
        {isBusy ? busyLabel : children}
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby={titleId}
        onClick={({ target, currentTarget }) =>
          target === currentTarget && currentTarget.close()
        }
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-gray-900 shadow-float backdrop:bg-black/45"
      >
        <div className="p-6">
          <h2 id={titleId} className="mb-2 text-heading-20 font-bold">
            {title}
          </h2>
          <p className="mb-6 text-body-14">{about}</p>
          <div className="flex flex-wrap justify-end gap-2">
            <Button tone="plain" onClick={() => dialog.current?.close()}>
              {cancel}
            </Button>
            <Button
              tone={confirmTone}
              onClick={() => {
                dialog.current?.close();
                onConfirm();
              }}
            >
              {confirm}
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
}
