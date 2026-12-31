import assert from "node:assert/strict";
import { test } from "node:test";
import { productLight } from "./productLight.ts";
import { motionResolution } from "./motionResolution.ts";
import { modelRenderer } from "./drawModel.ts";
import {
  detailView,
  wholeView,
  enlargedStageView,
  initialView,
  rotateView,
  stageModelSize,
  stageView,
  zoomView,
} from "./modelView.ts";

test("T-319-10 직접 돌려도 방송 각도는 유지하고 위아래 회전은 제한한다", () => {
  const original = initialView(90);
  const rotated = rotateView(original, -100, 90);
  assert.equal(rotated.yaw, 350);
  assert.equal(rotated.pitch, 60);
  assert.equal(rotateView(rotated, 40, -200).pitch, -60);
  assert.equal(rotateView(rotated, 40, -200).yaw, 30);
  assert.deepEqual(original, initialView(90));
});

test("T-319-10 선택한 지점을 확대하고 두 손가락을 옮기면 그만큼 따라간다", () => {
  const focus = { x: 0.25, y: -0.125 };
  const next = zoomView(initialView(180), 2, focus, { x: 0.125, y: 0.125 });
  assert.equal(next.x, -0.125);
  assert.equal(next.y, 0.25);
  const enlarged = zoomView(next, 10, focus, { x: 9, y: -9 });
  assert.equal(enlarged.zoom, 3);
  assert.equal(enlarged.x, 1);
  assert.equal(enlarged.y, -1);
  assert.deepEqual(zoomView(enlarged, 0.5), initialView(180));
});

test("T-319-10 직사각형 시청 화면에서 메시를 확대해도 방송용 정사각형 그림은 그대로다", () => {
  const mesh = {
    positions: new Float32Array([-2, -1, 0, 2, -1, 0, 0, 1, 0]),
    normals: new Float32Array(9),
    colors: new Uint8Array(12).fill(255),
    triangles: new Uint16Array([0, 1, 2]),
    radius: 2,
    height: 2,
  };
  let pixels: Uint8ClampedArray;
  const canvas = {
    clientHeight: 60,
    getContext: () => ({
      createImageData: (width: number, height: number) => ({
        width,
        height,
        data: new Uint8ClampedArray(width * height * 4),
      }),
      putImageData: (frame: ImageData) => {
        pixels = frame.data.slice();
      },
    }),
  } as unknown as HTMLCanvasElement;
  const render = modelRenderer(canvas, mesh, 120);
  const drawn = () =>
    pixels.filter((value, index) => index % 4 === 3 && value > 0).length;
  render(0, 0);
  const host = pixels!;
  assert.equal(canvas.height, 120);
  render(0, 0, initialView(0));
  assert.equal(canvas.width, 120);
  assert.equal(canvas.height, 60);
  const before = drawn();
  assert.ok(before > 2000);
  render(0, 0, zoomView(initialView(0), 3));
  assert.ok(drawn() > before);
  render(0, 0);
  assert.deepEqual(pixels!, host);
});

test("T-319-14 영상과 같은 크기와 위치에서 시작하고 손가락을 벌린 지점을 고정한다", () => {
  for (const ratio of [0.28, 0.76]) {
    const original = initialView(0);
    const start = stageView(original, ratio);
    const height = stageModelSize(ratio) * ratio;
    assert.ok(Math.abs(start.zoom * 375 * ratio - height) < 0.001);
    assert.ok(Math.abs(156 + (0.5 + start.y) * 375 + height / 2 - 505) < 0.001);
    const focus = { x: 0.1, y: -0.15 };
    const bigger = stageView(zoomView(original, 2, focus), ratio);
    assert.ok(Math.abs(focus.y - bigger.y - 2 * (focus.y - start.y)) < 0.001);
    assert.equal(bigger.zoom, 2 * start.zoom);
  }
});

test("T-319-16 방송 확대는 화면 중앙에서 시작하고 회전 후에도 전체가 보이는 배율을 넘지 않는다", () => {
  const view = { ...initialView(90), pitch: -35, x: 0.22, y: -0.3 };
  for (const aspect of [16 / 9, 390 / 844, 844 / 390]) {
    const size = stageModelSize(0.75);
    const start = size * Math.min(1 / 720, aspect / 1280);
    const fit = aspect < 1 ? 0.85 : 1.2;
    const middle = enlargedStageView({ ...view, zoom: 1.5 }, aspect, size, fit);
    assert.equal(middle.x, 0);
    assert.equal(middle.y, 0);
    assert.equal(middle.yaw, 90);
    assert.equal(middle.pitch, -35);
    assert.ok(Math.abs(middle.zoom - (start + fit) / 2) < 1e-6);
    for (const zoom of [2, 3]) {
      const frame = enlargedStageView({ ...view, zoom }, aspect, size, fit);
      assert.ok(Math.abs(frame.zoom - fit) < 1e-6);
    }
    assert.equal(enlargedStageView(view, aspect, size, 0.1).zoom, 0.1);
  }
});

test("T-319-21 전체 보기 한도와 부분 확대 배율·위치가 분리된다", () => {
  const full = rotateView(zoomView(initialView(90), 2), 10, 25);
  const detail = detailView(full, 1.75);
  const moved = detailView(detail, 5, { x: 0.25, y: -0.25 }, { x: 0, y: 0.1 });
  assert.equal(moved.detail, 3);
  assert.equal(moved.zoom, 2);
  assert.ok(moved.x < 0 && moved.y > 0);
  assert.equal(enlargedStageView(moved, 1, 320, 1.4).zoom, 1.4 * 3);
  assert.deepEqual(wholeView(moved), full);
  assert.equal(enlargedStageView(full, 1, 320, 1.4).zoom, 1.4);
});
test("T-319-22 투명한 배경이나 작은 반사광을 제외하고 상품 밝기에 맞춘다", () => {
  const dark = [35, 42, 61, 255],
    bright = [245, 237, 219, 255],
    empty = [0, 0, 0, 0];
  const tone = (...colors: number[][]) =>
    productLight(new Uint8ClampedArray(colors.flat()));
  assert.equal(tone(dark, dark, bright, empty), "dark");
  assert.equal(tone(bright, bright, dark, empty, empty, empty), "bright");
  assert.equal(tone([140, 134, 130, 255]), "neutral");
  assert.equal(tone(empty), "neutral");
});

test("T-319-23 느린 프레임이 이어질 때만 3D 해상도를 낮추고 조작이 끝나면 복구한다", () => {
  const quality = motionResolution();
  for (const elapsed of [100, 16, 18, 40, 40, 15, 16]) quality.sample(elapsed);
  assert.equal(quality.scale, 1);
  for (let i = 0; i < 3; i++) quality.sample(55);
  assert.equal(quality.scale, 0.75);
  for (let i = 0; i < 10; i++) quality.sample(50);
  assert.equal(quality.scale, 0.5);
  quality.reset();
  assert.equal(quality.scale, 1);
});
