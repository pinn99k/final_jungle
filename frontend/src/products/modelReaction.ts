import type { ModelView } from "./modelView";

const directions = [
  "MODEL_FRONT",
  "MODEL_RIGHT",
  "MODEL_BACK",
  "MODEL_LEFT",
] as const;
export type ModelReaction = (typeof directions)[number] | "MODEL_ZOOM";
export type OnModelReaction = (reaction: ModelReaction) => void;

// 등록 화면의 네 방향과 같은 기준이다. 원래 각도와 배율, 좌표는 보내지 않는다.
export function directionFor(yaw: number) {
  return directions[Math.round((((yaw % 360) + 360) % 360) / 90) % 4]!;
}

export function reportGesture(
  before: ModelView,
  after: ModelView,
  report?: OnModelReaction,
) {
  if (!report) return;
  if (before.yaw !== after.yaw) report(directionFor(after.yaw));
  if ((after.detail ?? after.zoom) > (before.detail ?? before.zoom))
    report("MODEL_ZOOM");
}
