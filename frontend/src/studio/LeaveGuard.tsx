import { useEffect, useRef } from "react";
import { useBlocker } from "react-router";
import { isLeaving, registerBroadcast } from "../app/leaving";
import { Button } from "../ui/parts";

/** 방송 중에 이 화면을 떠나면 송출이 멈춘다. 실수로 떠나지 않게 한 번 묻는다. */
export function LeaveGuard({ id, ai = false }: { id: number; ai?: boolean }) {
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      currentLocation.pathname !== nextLocation.pathname,
  );
  const dialog = useRef<HTMLDialogElement>(null);
  const blocked = blocker.state === "blocked";

  useEffect(() => {
    if (blocked) dialog.current?.showModal();
    else dialog.current?.close();
  }, [blocked]);

  useEffect(() => registerBroadcast(id), [id]);

  // 창을 닫거나 새로 고칠 때는 브라우저가 묻는다. 문구는 브라우저가 정한다.
  useEffect(() => {
    const ask = (event: BeforeUnloadEvent) => {
      if (!isLeaving()) event.preventDefault();
    };
    window.addEventListener("beforeunload", ask);
    return () => window.removeEventListener("beforeunload", ask);
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby="leave-title"
      // Esc로 닫은 것은 계속 방송하겠다는 뜻이다.
      onClose={() => blocker.state === "blocked" && blocker.reset()}
      className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-xl bg-white p-6 text-gray-900 shadow-float backdrop:bg-black/45"
    >
      <h2 id="leave-title" className="mb-2 text-heading-20 font-bold">
        방송 화면을 나갈까요?
      </h2>
      <p className="mb-6 text-body-14 break-keep">
        {ai
          ? "먼저 방송을 끝낸 뒤 나가세요. 지금 나가면 AI 진행이 멈추고 돌아와도 자동으로 재개되지 않아요. 켜진 방송은 내 방송에서 직접 끝내야 해요."
          : "나가면 시청자에게 영상이 가지 않아요. 방송은 끝나지 않고, 이 화면으로 돌아오면 영상이 다시 나가요."}
      </p>
      <div className="flex justify-end gap-2">
        <Button tone="plain" onClick={() => blocker.proceed?.()}>
          나가기
        </Button>
        <Button onClick={() => blocker.reset?.()}>계속 방송하기</Button>
      </div>
    </dialog>
  );
}
