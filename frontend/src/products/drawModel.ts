import type { ProductLight } from "./productLight";
import type { ProductMesh } from "./model";
import type { ModelView } from "./modelView";

const RAD = Math.PI / 180;

// 카메라와 빛을 고정하고 물체를 돌린다. 각도만 바꿀 때는 같은 메모리를 쓴다.
export function modelRenderer(
  canvas: HTMLCanvasElement,
  mesh: ProductMesh,
  outputSize?: number,
) {
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("이 기기에서는 3D를 표시할 수 없어요.");
  const { positions: p, normals: n, colors, triangles, height, radius } = mesh;
  const xyz = new Float32Array(p.length),
    rgb = new Uint8ClampedArray(p.length);
  let frame: ImageData, depth: Float32Array;
  return (
    yaw: number,
    pitch: number,
    view?: ModelView,
    lightProfile: ProductLight = "neutral",
    resolution = 1,
  ) => {
    const ambient =
      lightProfile === "dark" ? 0.74 : lightProfile === "bright" ? 0.51 : 0.62;
    const w = outputSize ?? canvas.clientWidth;
    const h = view ? canvas.clientHeight : w;
    if (!w || !h) return;
    // 큰 화면에서도 매 프레임 처리할 픽셀 수를 제한한다.
    const density = outputSize ? 1 : window.devicePixelRatio;
    const ratio =
      resolution * Math.min(density, (view ? 1024 : 600) / Math.max(w, h));
    const width = Math.max(1, Math.round(w * ratio));
    const rows = Math.max(1, Math.round(h * ratio));
    if (!frame || frame.width !== width || frame.height !== rows) {
      canvas.width = width;
      canvas.height = rows;
      frame = ctx.createImageData(width, rows);
      depth = new Float32Array(width * rows);
    }
    const cs = Math.cos(-yaw * RAD),
      sn = Math.sin(-yaw * RAD),
      ce = Math.cos(pitch * RAD),
      se = Math.sin(pitch * RAD);
    let left = Infinity,
      right = -Infinity,
      top = Infinity,
      bottom = -Infinity;
    const screen = frame.data;
    depth.fill(-Infinity);
    screen.fill(0);
    for (let i = 0, j = 0; i < p.length; i += 3, j += 4) {
      const x = p[i] * cs - p[i + 2] * sn,
        z = p[i] * sn + p[i + 2] * cs;
      const y = z * se - p[i + 1] * ce;
      xyz[i] = x;
      xyz[i + 1] = y;
      left = Math.min(left, x);
      right = Math.max(right, x);
      top = Math.min(top, y);
      bottom = Math.max(bottom, y);
      xyz[i + 2] = z * ce + p[i + 1] * se;
      const nx = n[i] * cs - n[i + 2] * sn,
        nz = n[i] * sn + n[i + 2] * cs;
      const light =
        ambient +
        0.46 * Math.max(0, -0.42 * nx + 0.72 * n[i + 1] + 0.55 * nz) +
        0.08 * Math.max(0, 0.5 * nx + 0.35 * n[i + 1] - 0.7 * nz);
      for (let k = 0; k < 3; k++)
        rgb[i + k] = 255 * Math.pow((light * colors[j + k]) / 255, 1 / 2.2);
    }
    // 방송 합성의 세 장면은 같은 축척을 쓴다. 직접 볼 때는 측면도 충분히 크게 맞춘다.
    const spanX = view ? right - left : 2 * radius;
    const spanY = view ? bottom - top : height * ce + 2 * radius * Math.abs(se);
    const scale =
      Math.min((0.93 * width) / spanX, (0.9 * rows) / spanY) *
      (view?.zoom ?? 1);
    if (!Number.isFinite(scale))
      throw new Error("상품의 크기를 확인할 수 없어요.");
    // 확대 후 좁은 면으로 돌아도 상품이 화면 밖으로 완전히 밀리지 않게 한다.
    const shift = (low: number, high: number, size: number, offset: number) => {
      const limit = Math.max(0, ((high - low) * scale - size) / 2);
      return (
        Math.max(-limit, Math.min(limit, offset * size)) -
        ((low + high) * scale) / 2
      );
    };
    const cx = width / 2 + (view ? shift(left, right, width, view.x) : 0);
    const cy = rows / 2 + (view ? shift(top, bottom, rows, view.y) : 0);
    for (let i = 0; i < xyz.length; i += 3) {
      xyz[i] = cx + xyz[i] * scale;
      xyz[i + 1] = cy + xyz[i + 1] * scale;
    }
    // 큰 삼각형을 겹겹이 넣은 파일이 영상 재생을 막지 못하게 한다.
    let budget = width * rows * 40 + triangles.length;
    for (let i = 0; i < triangles.length; i += 3) {
      const a = triangles[i] * 3,
        b = triangles[i + 1] * 3,
        d = triangles[i + 2] * 3;
      const x = xyz[a],
        y = xyz[a + 1];
      const bx = xyz[b] - x,
        by = xyz[b + 1] - y,
        dx = xyz[d] - x,
        dy = xyz[d + 1] - y;
      const det = bx * dy - by * dx;
      if (!det) continue;
      const x1 = Math.max(0, Math.ceil(Math.min(x, xyz[b], xyz[d]))),
        x2 = Math.min(width - 1, Math.floor(Math.max(x, xyz[b], xyz[d])));
      const y1 = Math.max(0, Math.ceil(Math.min(y, xyz[b + 1], xyz[d + 1]))),
        y2 = Math.min(
          rows - 1,
          Math.floor(Math.max(y, xyz[b + 1], xyz[d + 1])),
        );
      if (x1 > x2 || y1 > y2) continue;
      budget -= (x2 - x1 + 1) * (y2 - y1 + 1);
      if (budget < 0) throw new Error("3D가 너무 복잡해요.");
      // 삼각형 안에서 세 꼭짓점의 색을 섞고 가장 앞에 있는 면만 남긴다.
      for (let row = y1; row <= y2; row++)
        for (let column = x1; column <= x2; column++) {
          const u = ((column - x) * dy - (row - y) * dx) / det,
            v = ((row - y) * bx - (column - x) * by) / det,
            t = 1 - u - v;
          if (u < 0 || v < 0 || t < 0) continue;
          const z = t * xyz[a + 2] + u * xyz[b + 2] + v * xyz[d + 2],
            k = row * width + column;
          if (depth[k] >= z) continue;
          depth[k] = z;
          for (let c = 0; c < 3; c++)
            screen[4 * k + c] =
              t * rgb[a + c] + u * rgb[b + c] + v * rgb[d + c];
          screen[k * 4 + 3] = 255;
        }
    }
    ctx.putImageData(frame, 0, 0);
  };
}
