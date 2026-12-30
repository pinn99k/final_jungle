import type { AiBroadcast } from "../api/aiBroadcasts";

const SOON = 3_000;
const WAITING = 60_000;

/**
 * 맡긴 방송을 몇 밀리초 뒤에 다시 볼지. 볼 일이 없으면 false다.
 * AI가 일하는 동안에는 자주 보고, 승인한 뒤에는 시작 시각에 맞춰 봐서 켜지면 끝내기 버튼을 보인다.
 */
export function lookAgain(
  broadcast: Pick<AiBroadcast, "status" | "step" | "startsAt"> | undefined,
  now: number,
): number | false {
  if (broadcast?.status !== "SCHEDULED") return false;
  if (broadcast.step === "READING" || broadcast.step === "WRITING") return SOON;
  if (broadcast.step !== "APPROVED") return false;
  // 화면을 가려 두면 그때의 확인은 건너뛴다. 돌아왔을 때 오래 기다리지 않도록 1분을 넘기지 않는다.
  return Math.min(
    WAITING,
    Math.max(SOON, Date.parse(broadcast.startsAt) - now),
  );
}
