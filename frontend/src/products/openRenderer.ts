import { modelRenderer } from "./drawModel";
import type { ProductLight } from "./productLight";
import type { ProductModel } from "./model";
import { enlargedStageView, type ModelView } from "./modelView";

export async function openRenderer(
  canvas: HTMLCanvasElement,
  mesh: ProductModel,
  signal: AbortSignal,
  outputSize?: number,
) {
  if ("draco" in mesh) {
    const { dracoRenderer } = await import("./dracoRenderer");
    signal.throwIfAborted();
    return dracoRenderer(canvas, mesh, signal, outputSize);
  }
  const render = modelRenderer(canvas, mesh, outputSize);
  return {
    heightRatio: Math.min(0.9, (0.93 * mesh.height) / (2 * mesh.radius)),
    draw(
      view: ModelView,
      stage = false,
      light: ProductLight = "neutral",
      resolution = 1,
    ) {
      if (!outputSize && (!canvas.clientWidth || !canvas.clientHeight))
        return false;
      // 소프트웨어 렌더러는 배율 1에서 이미 현재 각도의 상품 전체를 맞춘다.
      const frame =
        stage && view.zoom > 1
          ? enlargedStageView(
              view,
              canvas.clientWidth / canvas.clientHeight,
              375,
              1,
            )
          : view;
      render(
        view.yaw,
        view.pitch,
        outputSize ? undefined : frame,
        stage && view.zoom > 1 ? light : "neutral",
        resolution,
      );
      return true;
    },
    dispose() {
      canvas.width = 0;
    },
  };
}
