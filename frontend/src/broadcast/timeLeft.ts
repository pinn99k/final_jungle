/** 보는 사람마다 영상 요금이 나가므로, 켜 두고 떠나도 이만큼만 튼다. */
const PREVIEW_MS = 30_000;

/** 방송 하나의 남은 시간. 화면에서 사라졌다 나와도 이어 세려면 부르는 쪽이 갖고 있는다. */
export type TimeLeft = { current: number };
export const newTimeLeft = (): TimeLeft => ({ current: PREVIEW_MS });
