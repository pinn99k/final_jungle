import { GestureIcon } from "../ui/icons";
import { Soon } from "../ui/Soon";

/** 손동작이 놓일 자리. 손동작으로 하는 일은 버튼으로도 되므로 채팅 접기를 함께 둔다. */
export function GestureControls({ className }: { className: string }) {
  return (
    <div
      role="group"
      aria-label="손동작"
      className={`stage-gestures flex gap-2 ${className}`}
    >
      <Soon feature="R-302">채팅 접기</Soon>
      <Soon feature="R-301">
        <GestureIcon className="size-5" />
        손동작 켜기
      </Soon>
    </div>
  );
}
