// 눈, 눈썹, 입을 선으로 그린다. 값이 이어져서 어떤 표정 사이도 부드럽게 넘어간다.
import { model, type Point as Spot } from "./model";

export type Face = {
  /** 입 벌림 0~1 */
  open: number;
  /** -1은 오므림, 1은 옆으로 벌림 */
  wide: number;
  smile: number;
  brow: number;
  tilt: number;
  /** 눈 뜬 정도. 0은 감음 */
  lid: number;
  /** 0~1, 눈웃음 */
  grin: number;
  gazeX: number;
  gazeY: number;
};

const { min, max, sqrt, abs, pow } = Math;
const mix = (a: number, b: number, k: number) => a + (b - a) * k;

function line(
  c: CanvasRenderingContext2D,
  points: readonly Spot[],
  start = true,
) {
  points.forEach(([x, y], i) =>
    i || !start ? c.lineTo(x, y) : c.moveTo(x, y),
  );
}

/** 점들을 이은 선에서 x 자리의 높이 */
function height(points: readonly Spot[], x: number) {
  if (x <= points[0][0]) return points[0][1];
  for (let i = 1; i < points.length; i++) {
    const [ax, ay] = points[i - 1],
      [bx, by] = points[i];
    if (x <= bx) return mix(ay, by, (x - ax) / (bx - ax));
  }
  return points[points.length - 1][1];
}

/**
 * 눈 하나. 속눈썹 그림을 세로로 잘게 나눠, 조각마다 감은 눈의 선까지 내린다.
 * 그래서 뜬 눈과 감은 눈 사이의 모든 순간이 이어진다.
 */
function eye(
  c: CanvasRenderingContext2D,
  sheet: CanvasImageSource,
  side: "left" | "right",
  f: Face,
) {
  const e = model.eyes[side],
    k = model.colour;
  const first = e.up[0][0],
    last = e.up[e.up.length - 1][0],
    lid = f.lid;
  const drop = (x: number) => {
    const inside = min(last, max(first, x));
    const shut = mix(height(e.shut, inside), height(e.grin, inside), f.grin),
      off = abs(x - inside);
    return (shut - height(e.up, inside)) * (1 - lid) * max(0, 1 - off / 70);
  };
  const steps = 26,
    up: Spot[] = [],
    low: Spot[] = [];
  for (let i = 0; i <= steps; i++) {
    const x = mix(first, last, i / steps),
      top = height(e.up, x) + drop(x);
    up.push([x, top]);
    low.push([x, max(top, height(e.low, x) - f.grin * 10)]);
  }
  if (lid > 0.05) {
    c.save();
    c.beginPath();
    line(c, up);
    line(c, [...low].reverse(), false);
    c.closePath();
    c.clip();
    const [, iy, rx, ry] = e.iris,
      top = iy - ry,
      white = c.createLinearGradient(0, top, 0, iy + ry);
    white.addColorStop(0, k.whiteShade);
    white.addColorStop(0.42, k.whiteShade);
    white.addColorStop(0.5, k.white);
    c.fillStyle = white;
    c.fillRect(first, top - 20, last - first, ry * 2 + 40);
    const [px, py, pw, ph, ox, oy] = model.part[`iris_${side}`];
    c.drawImage(
      sheet,
      px,
      py,
      pw,
      ph,
      ox + f.gazeX * rx * 0.34,
      oy + f.gazeY * ry * 0.2,
      pw,
      ph,
    );
    // 눈꺼풀이 눈동자에 드리운 그늘
    c.beginPath();
    line(c, up);
    line(c, up.map(([x, y]): Spot => [x, y + ry * 0.36]).reverse(), false);
    c.closePath();
    c.fillStyle = k.lidShadow;
    c.fill();
    c.restore();
  }
  const under = model.part[`low_${side}`];
  c.globalAlpha = min(1, lid * 1.6) * 0.9 + 0.1 * (1 - f.grin);
  c.drawImage(
    sheet,
    under[0],
    under[1],
    under[2],
    under[3],
    under[4],
    under[5] - f.grin * 10,
    under[2],
    under[3],
  );
  c.globalAlpha = 1;
  const [px, py, pw, ph, ox, oy] = model.part[`lash_${side}`],
    flat = 1 - 0.3 * (1 - min(1, lid));
  for (let i = 0; i < pw; i += SLICE) {
    const x = ox + i + SLICE / 2,
      foot = height(e.up, min(last, max(first, x))),
      y = foot + drop(x) - (foot - oy) * flat;
    c.drawImage(
      sheet,
      px + i,
      py,
      min(SLICE, pw - i),
      ph,
      ox + i,
      y,
      min(SLICE, pw - i) + 0.6,
      ph * flat,
    );
  }
}
const SLICE = 3;

function brow(c: CanvasRenderingContext2D, side: number, f: Face) {
  const b = model.brow,
    [cx, cy] = side < 0 ? b.left : b.right,
    w = b.width;
  c.save();
  c.translate(cx, cy - f.brow);
  c.globalAlpha = 0.92;
  c.scale(side, 1);
  const up: Spot[] = [],
    low: Spot[] = [];
  for (let i = 0; i <= 20; i++) {
    const u = -1 + i / 10;
    const y =
      -b.arch * (1 - pow(u - 0.25, 2) * 0.72) +
      b.drop * max(0, u) -
      f.tilt * -u * 0.9;
    const half =
      b.thick *
      0.5 *
      (u < -0.7
        ? mix(0.55, 1, (u + 1) / 0.3)
        : mix(1, 0.12, max(0, (u + 0.1) / 1.1)));
    up.push([u * w, y - half]);
    low.push([u * w, y + half]);
  }
  c.beginPath();
  line(c, up);
  line(c, low.reverse(), false);
  c.closePath();
  c.fillStyle = model.colour.brow;
  c.fill();
  c.restore();
}

function mouth(c: CanvasRenderingContext2D, f: Face) {
  const m = model.mouth,
    k = model.colour;
  c.save();
  c.translate(m.at[0], m.at[1]);
  c.lineJoin = c.lineCap = "round";
  const round = max(0, -f.wide),
    broad = max(0, f.wide);
  const w =
    m.width *
    (1 +
      broad * 0.12 * f.open -
      round * 0.52 * min(1, f.open * 2.5) -
      f.open * 0.12);
  const o = m.open * f.open * (1 - broad * 0.42) * (1 - round * 0.28);
  const curve =
    m.curve *
    f.smile *
    (1 - round * 0.7 * min(1, f.open * 2)) *
    (1 - f.open * 0.35);
  const up: Spot[] = [],
    low: Spot[] = [],
    N = 32;
  for (let i = 0; i <= N; i++) {
    const u = -1 + (2 * i) / N,
      bend = -curve * (u * u - 0.4),
      belly = sqrt(max(0, 1 - pow(abs(u), 2.4)));
    up.push([u * w, bend - o * 0.16 * belly]);
    low.push([u * w, bend + o * 0.84 * belly]);
  }
  // 아랫입술
  c.beginPath();
  line(c, low.slice(4, -4));
  c.quadraticCurveTo(0, low[N / 2][1] + m.width * 0.46, low[4][0], low[4][1]);
  c.fillStyle = k.lowerLip;
  c.fill();
  if (o > 1.5) {
    const shape = () => {
      c.beginPath();
      line(c, up);
      line(c, [...low].reverse(), false);
      c.closePath();
    };
    shape();
    c.fillStyle = k.mouth;
    c.fill();
    c.save();
    shape();
    c.clip();
    c.beginPath();
    c.ellipse(0, o * 0.84 + curve * 0.4, w * 0.62, o * 0.46, 0, 0, 7);
    c.fillStyle = k.tongue;
    c.fill();
    if (o > 9 && round < 0.5) {
      const deep = min(o * 0.26, m.open * 0.2);
      c.beginPath();
      line(c, up);
      line(
        c,
        [...up]
          .reverse()
          .map(([x, y]): Spot => [x * 0.9, y + deep * (1 - pow(x / w, 4))]),
        false,
      );
      c.closePath();
      c.fillStyle = "#fffaf6";
      c.fill();
    }
    c.restore();
    c.beginPath();
    line(c, low);
    c.strokeStyle = k.lip;
    c.lineWidth = m.line * 0.8;
    c.stroke();
  }
  c.beginPath();
  line(c, up);
  c.strokeStyle = k.lipLine;
  c.lineWidth = m.line;
  c.stroke();
  // 입꼬리와 아랫입술
  c.lineWidth = m.line * 1.15;
  for (const s of [0, N]) {
    const [x, y] = up[s],
      out = s ? 1 : -1;
    c.beginPath();
    c.moveTo(x - out * 3, y + 1);
    c.quadraticCurveTo(x, y, x + out * 2.5, y - 2.2 * f.smile);
    c.stroke();
  }
  // 아랫입술의 빛
  c.fillStyle = "rgba(255,255,255,.85)";
  for (const s of [-1, 1]) {
    c.beginPath();
    c.ellipse(
      s * w * 0.13,
      low[N / 2][1] + m.width * 0.16,
      w * 0.055,
      w * 0.03,
      0,
      0,
      7,
    );
    c.fill();
  }
  c.restore();
}

export function drawFace(
  c: CanvasRenderingContext2D,
  sheet: CanvasImageSource,
  f: Face,
) {
  const [x, y, w, h] = model.face.box;
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.clearRect(0, 0, w, h);
  c.setTransform(1, 0, 0, 1, -x, -y);
  // 웃거나 놀라면 볼이 붉어진다
  const warm = max(0, f.smile - 0.8) * 0.3 + f.grin * 0.16;
  for (const side of ["left", "right"] as const) {
    const [bx, iy, , ry] = model.eyes[side].iris,
      by = iy + ry * 2;
    const g = c.createRadialGradient(bx, by, 0, bx, by, 78);
    g.addColorStop(0, `rgba(255,128,112,${warm})`);
    g.addColorStop(1, "rgba(255,128,112,0)");
    c.fillStyle = g;
    c.fillRect(bx - 80, by - 80, 160, 160);
  }
  mouth(c, f);
  eye(c, sheet, "left", f);
  eye(c, sheet, "right", f);
  brow(c, -1, f);
  brow(c, 1, f);
}
