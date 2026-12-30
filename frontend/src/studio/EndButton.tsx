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
        className="min-w-24 shrink-0 px-3! lg:min-w-30"
        disabled={busy}
        onClick={() => dialog.current?.showModal()}
      >
        {busy ? "끝내는 중" : "방송 끝내기"}
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby="end-title"
        aria-describedby="end-description"
        onClick={({ target, currentTarget }) =>
          target === currentTarget && currentTarget.close()
        }
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-gray-900 shadow-float backdrop:bg-gray-900/35"
      >
        <div className="p-6">
          <h2 id="end-title" className="mb-2 text-heading-20 font-extrabold">
            방송을 끝낼까요?
          </h2>
          <p
            id="end-description"
            className="mb-6 text-body-15 leading-relaxed break-keep text-gray-500"
          >
            끝난 방송은 다시 켤 수 없어요. 시청 중인 영상은 멈추고, 주문하던
            사람은 구매를 마칠 수 있어요.
          </p>
          <div className="flex flex-wrap justify-end gap-2 max-sm:[&>button]:grow">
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
