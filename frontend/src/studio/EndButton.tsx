import { useRef } from "react";
import { Button } from "../ui/parts";

/** 방송 끝내기. 되돌릴 수 없어 한 번 더 묻는다. 묻는 동안에도 화면이 밀리지 않게 대화 상자로 띄운다. */
export function EndButton({
  busy,
  onEnd,
}: {
  busy: boolean;
  onEnd: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  return (
    <>
      <Button
        tone="danger"
        className="shrink-0"
        onClick={() => dialog.current?.showModal()}
      >
        방송 끝내기
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby="end-title"
        onClick={({ target, currentTarget }) =>
          target === currentTarget && currentTarget.close()
        }
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-xl bg-dark-panel text-dark-text shadow-float backdrop:bg-black/60"
      >
        <div className="p-6">
          <h2 id="end-title" className="mb-2 text-heading-20 font-bold">
            방송을 끝낼까요?
          </h2>
          <p className="mb-6 text-body-14">
            보던 사람 모두의 영상이 멈춰요. 끝난 방송은 다시 켤 수 없어요.
          </p>
          <div className="flex justify-end gap-2">
            <Button tone="plain" onClick={() => dialog.current?.close()}>
              계속 방송하기
            </Button>
            <Button
              tone="danger"
              disabled={busy}
              onClick={() => {
                dialog.current?.close();
                onEnd();
              }}
            >
              끝내기
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
}
