import test from "node:test";
import assert from "node:assert/strict";
import {
  isLoopback,
  localPresentation,
  stageProduct,
  openLocalViewer,
  stopLocalViewer,
} from "./localPresentation.ts";

test("T-318-7 로컬 시연을 이 컴퓨터의 주소로만 한정한다", () => {
  for (const host of ["localhost", "127.0.0.1", "[::1]"])
    assert.equal(isLoopback(host), true);
  for (const host of ["localhost.example", "example.com", "192.168.0.2"])
    assert.equal(isLoopback(host), false);
});

test("T-318-7 직접 연 창에서 같은 방송만 보며 진행 창 또는 영상이 끝나면 표지로 돌아간다", () => {
  const location = new URL("http://127.0.0.1:5173");
  const viewer = { location } as unknown as Window;
  const host = { location, closed: false, open: () => viewer };
  viewer.opener = host;
  const track = { readyState: "live" };
  const stream = { getVideoTracks: () => [track] } as unknown as MediaStream;
  const another = { location, opener: host } as unknown as Window;
  Object.defineProperty(globalThis, "window", {
    value: host,
    configurable: true,
  });
  try {
    assert.equal(localPresentation(1, viewer), undefined);
    assert.ok(openLocalViewer(1, stream));
    assert.equal(localPresentation(1, viewer)?.stream, stream);
    assert.equal(localPresentation(2, viewer), undefined);
    assert.equal(localPresentation(1, another), undefined);
    host.closed = true;
    assert.equal(localPresentation(1, viewer), undefined);
    host.closed = false;
    host.location = new URL("http://127.0.0.1:5174");
    assert.equal(localPresentation(1, viewer), undefined);
    host.location = location;
    track.readyState = "ended";
    assert.equal(localPresentation(1, viewer), undefined);
    track.readyState = "live";
    stopLocalViewer(stream);
    assert.equal(localPresentation(1, viewer), undefined);
  } finally {
    Reflect.deleteProperty(globalThis, "window");
  }
});

test("T-319-10 방송에 쓴 모델과 현재 대사만 공유하고 같은 장면에서는 다시 알리지 않는다", () => {
  const mesh = {} as Parameters<typeof stageProduct>[1];
  const item = stageProduct("소파", mesh);
  assert.equal(item.mesh, mesh);
  const heard: unknown[] = [];
  const stop = item.subscribe(() => heard.push(item.current()));
  const clip = {
    direction: "후면",
    text: "뒷모습입니다.",
    audio: "음성",
  } as const;
  item.present(clip);
  item.present(clip);
  item.present({ direction: "후면", text: "등받이도 보세요." });
  stop();
  item.present({ direction: "정면", text: "앞입니다." });
  assert.deepEqual(heard, [
    { direction: "후면", text: "뒷모습입니다." },
    { direction: "후면", text: "등받이도 보세요." },
  ]);
  assert.equal(item.current()?.direction, "정면");
});
