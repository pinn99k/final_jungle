import type { ReleasedBy } from "../api/broadcasts";
import { Button } from "../ui/parts";
import type { useSpeechWarnings } from "./useSpeechWarnings";

const DONE: Record<ReleasedBy, string> = {
  CORRECTED:
    "바로잡았어요. 소리가 다시 나가요. 시청자에게 한 번 더 말해 주세요.",
  HOST: "소리를 다시 켰어요.",
  LOST: "확인하지 못해 소리를 켰어요.",
  ENDED: "",
};

/** 소리가 꺼진 까닭과 다시 켜는 방법. 쇼호스트에게만 보인다. */
export function SpeechWarningBox({
  open,
  unsure,
  unread,
  done,
  release,
  micOff = false,
}: ReturnType<typeof useSpeechWarnings> & { micOff?: boolean }) {
  if (micOff && !open.length) return null;
  if (open.length === 0 && unread) {
    return (
      <p role="status" className="font-bold text-danger">
        소리를 내보내도 되는지 확인하지 못해 잠시 껐어요. 이어지지 않으면 30초
        뒤에 소리를 켜요.
      </p>
    );
  }
  if (open.length === 0) {
    return done ? (
      <p role="status" className="font-bold">
        {DONE[done]}
      </p>
    ) : null;
  }
  const kinds = [...new Set(open.map((each) => each.kind))].map((kind) =>
    open.filter((each) => each.kind === kind),
  );
  return (
    <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-2 gap-y-1 rounded-md border border-danger bg-danger-soft p-2 break-keep wrap-anywhere">
      <div role="alert" className="contents">
        <b className="text-danger">
          소리가 꺼졌어요. 시청자에게 들리지 않아요.
        </b>
        {/* 걸린 말이 늘어 상자가 길어져도 보이게 첫 줄에 둔다. */}
        <Button
          tone="danger"
          className="col-start-2 row-start-1"
          onClick={release}
        >
          잘못 걸렸어요
        </Button>
        {kinds.map((same) => (
          <p key={same[0].kind} className="col-span-2">
            <b>걸린 말: {same.map(({ word }) => `“${word}”`).join(", ")}</b>{" "}
            {same[0].reason} 이렇게 고쳐 말하세요: {same[0].advice}
          </p>
        ))}
      </div>
      <p role="status" className="col-span-2">
        {micOff
          ? "마이크를 켠 뒤 바로잡는 말을 해 주세요."
          : unsure || unread
            ? "말을 확인할 수 없어요. 이어지지 않으면 30초 뒤에 소리를 켜요."
            : "듣고 있어요. 고쳐 말하면 소리가 다시 나가요."}
      </p>
    </div>
  );
}
