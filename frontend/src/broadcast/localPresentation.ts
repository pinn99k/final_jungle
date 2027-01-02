import type { ProductModel } from "../products/model";
import type { Line } from "../studio/presenterScript";

// 등록된 모델과 이번 방송에만 쓸 모델이 다를 수 있어 진행자가 승인한 것을 그대로 쓴다.
export function stageProduct(name: string, mesh: ProductModel) {
  let line: Line | undefined;
  // 시청 창이 닫히는 중에 오류가 나도 진행자의 재생 루프에는 전파하지 않는다.
  const changes = new EventTarget();
  return {
    name,
    mesh,
    current: () => line,
    subscribe(listener: () => void) {
      changes.addEventListener("change", listener);
      return () => changes.removeEventListener("change", listener);
    },
    present({ direction, text }: Line) {
      if (line?.direction === direction && line.text === text) return;
      line = { direction, text };
      changes.dispatchEvent(new Event("change"));
    },
  };
}
export type StageProduct = ReturnType<typeof stageProduct>;

type LocalWindow = Window & {
  salguPresentation?: {
    id: number;
    stream: MediaStream;
    viewer: Window;
    product?: StageProduct;
  };
};

export function isLoopback(host: string) {
  return host === "localhost" || host === "127.0.0.1" || host === "[::1]";
}

// 영상 주소를 발급하지 않는다. 진행 창이 직접 연 시청 창 한 곳만 원본을 빌려 쓴다.
export function openLocalViewer(
  id: number,
  stream: MediaStream,
  product?: StageProduct,
) {
  const host: LocalWindow = window;
  if (!isLoopback(host.location.hostname)) return false;
  const viewer = host.open(
    `/broadcasts/${id}`,
    `salgu-viewer-${id}`,
    "popup,width=1140,height=800",
  );
  if (!viewer) return false;
  host.salguPresentation = { id, stream, viewer, product };
  return true;
}

export function stopLocalViewer(stream: MediaStream) {
  const host: LocalWindow = window;
  if (host.salguPresentation?.stream === stream) delete host.salguPresentation;
}

export function localPresentation(id: number, viewer: Window) {
  if (!isLoopback(viewer.location.hostname)) return;
  try {
    const host: LocalWindow | null = viewer.opener;
    if (!host || host.closed || host.location.origin !== viewer.location.origin)
      return;
    const show = host.salguPresentation;
    if (show?.id !== id || show.viewer !== viewer) return;
    if (
      show.stream.getVideoTracks().some((track) => track.readyState === "live")
    )
      return show;
  } catch {
    // 진행 창이 다른 출처로 이동하면 브라우저가 접근을 막는다. 상품 표지로 돌아간다.
    return;
  }
}
