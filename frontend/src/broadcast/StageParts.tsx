import type { LiveBroadcast } from "../api/broadcasts";
import { Button } from "../ui/parts";
import "./stage.css";

/** 이보다 적을 때는 실제 방송 목록 뒤에 모의 방송을 따로 표시한다. */
export const FULL_LIST = 3;

export function SolidPlay() {
  return (
    <svg
      viewBox="0 0 20 20"
      width="18"
      height="18"
      aria-hidden
      fill="currentColor"
    >
      <path d="M4 3.5c0-1.55 1.4-2.25 2.7-1.52l11 6.55a1.7 1.7 0 0 1 0 2.94l-11 6.55C5.4 18.8 4 18 4 16.5Z" />
    </svg>
  );
}

/** 선택한 방송이 끝나면 다음 방송을 자동 재생하지 않는다. */
export function StageEnded({
  channel,
  onNext,
}: {
  channel: LiveBroadcast;
  onNext: () => void;
}) {
  return (
    <div className="stage-ended">
      <p className="truncate text-body-15">{channel.title}</p>
      <strong role="status">방송이 끝났어요</strong>
      <Button onClick={onNext}>다른 방송 보기</Button>
    </div>
  );
}
