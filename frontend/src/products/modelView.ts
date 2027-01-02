// 이동량과 확대 기준점은 캔버스 중앙을 원점으로 한 너비·높이 비율이다.
type Point = { x: number; y: number };
export type ModelView = Point & {
  yaw: number;
  pitch: number;
  zoom: number;
  detail?: number;
};

const center = { x: 0, y: 0 };

// 진행 화면의 1280×720 합성 좌표. 영상과 같은 배율로 시작하고 이름과 가격 사이는 넘지 않는다.
export const stageModelSize = (heightRatio: number) =>
  Math.min(654, 349 / heightRatio);

export function stageView(view: ModelView, heightRatio: number): ModelView {
  const size = stageModelSize(heightRatio);
  const height = 375;
  const centerY = 505 - (size * heightRatio) / 2;
  return {
    ...view,
    zoom: (view.zoom * size) / height,
    y: view.y + view.zoom * ((centerY - 156) / height - 0.5),
  };
}

// 방송 확대는 상품 칸의 원래 크기에서 시작해, 화면 안에 온전히 들어가는 크기에서 멈춘다.
export const stageZoomLimit = 2;

export function enlargedStageView(
  view: ModelView,
  aspect: number,
  slotSize: number,
  fit: number,
): ModelView {
  // 부분 확대는 상품 전체를 맞춘 배율에서만 시작하고 일반 확대 한도와 분리한다.
  if (view.detail !== undefined) return { ...view, zoom: fit * view.detail };
  const original = Math.min(fit, slotSize * Math.min(1 / 720, aspect / 1280));
  const progress = Math.min(1, (view.zoom - 1) / (stageZoomLimit - 1));
  return { ...view, ...center, zoom: original + (fit - original) * progress };
}

export function initialView(yaw: number): ModelView {
  return { yaw, pitch: 0, zoom: 1, ...center };
}

export function rotateView(
  view: ModelView,
  yaw: number,
  pitch: number,
): ModelView {
  return {
    ...view,
    yaw: (((view.yaw + yaw) % 360) + 360) % 360,
    pitch: Math.max(-60, Math.min(60, view.pitch + pitch)),
  };
}

export function zoomView(
  view: ModelView,
  target: number,
  focus: Point = center,
  move: Point = center,
): ModelView {
  const zoom = Math.min(3, Math.max(1, target));
  if (zoom === 1) return { ...view, zoom, ...center };
  const limit = (zoom - 1) / 2;
  const offset = (axis: keyof Point) => {
    const pos = focus[axis] + (view[axis] - focus[axis]) * (zoom / view.zoom);
    return Math.min(limit, Math.max(-limit, pos + move[axis]));
  };
  return { ...view, zoom, x: offset("x"), y: offset("y") };
}

export function detailView(
  view: ModelView,
  target: number,
  focus?: Point,
  move?: Point,
): ModelView {
  const next = zoomView(
    { ...view, zoom: view.detail ?? 1 },
    target,
    focus,
    move,
  );
  return { ...next, zoom: view.zoom, detail: next.zoom };
}

export function wholeView(view: ModelView): ModelView {
  return { ...initialView(view.yaw), pitch: view.pitch, zoom: view.zoom };
}
