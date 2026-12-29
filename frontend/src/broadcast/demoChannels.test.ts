import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import {
  demoChannels,
  introducing,
  onAirAt,
  previewVideo,
} from "./demoChannels.ts";
import { deskProducts, deskVideo } from "./deskBroadcast.ts";
import { demoDuration, demoProducts, sceneAt } from "./demoTimeline.ts";

/** 시연 녹화본을 나눠 트는 세 편. */
const replays = demoChannels.filter(({ own }) => !own);

test("T-312-1 서로 다른 모의 방송에 짧은 무음 예고편을 따로 배포한다", () => {
  assert.equal(new Set(demoChannels.map((c) => c.id)).size, 4);
  assert.deepEqual(
    replays.map((c) => c.product),
    demoProducts,
  );
  const clips = demoChannels.map((c) =>
    readFileSync(new URL(`../../public${previewVideo(c)}`, import.meta.url)),
  );
  for (const [i, clip] of clips.entries()) {
    assert.equal(clip.toString("ascii", 4, 8), "ftyp");
    assert.ok(
      clip.indexOf("moov") > 0 && clip.indexOf("moov") < clip.indexOf("mdat"),
    );
    assert.ok(clip.includes("vide") && !clip.includes("soun"));
    assert.ok(clips.slice(0, i).every((other) => !clip.equals(other)));
  }
});

test("T-312-1 모의 방송의 모든 구간이 녹화본 안에 있고 해당 상품을 소개한다", () => {
  for (const channel of replays) {
    for (const [from, to] of channel.spans) {
      assert.ok(0 <= from && from < to && to <= demoDuration);
      for (let time = from; time < to; time += 0.25) {
        const scene = sceneAt(time);
        if (scene) assert.equal(scene.product, channel.product);
      }
    }
  }
});

test("T-312-1 구간 끝에서 다른 상품을 건너뛰고 마지막 구간 뒤에 첫 장면으로 돌아간다", () => {
  const [set, soap, toothpaste] = replays;
  assert.equal(onAirAt(set, 59999).time, 71.999);
  assert.equal(onAirAt(set, 60000).time, 400);
  assert.equal(onAirAt(set, 94000).time, 957);
  assert.equal(onAirAt(soap, 263000).time, 441);
  assert.equal(onAirAt(set, 180000).time, 12);
  assert.equal(onAirAt(soap, 503000).time, 92);
  assert.equal(onAirAt(toothpaste, 157000).time, 707);
});

test("T-312-1 시청을 멈추거나 채널을 바꿔도 편성 시간은 계속 흐른다", () => {
  const now = Date.UTC(2026, 11, 29, 6, 0, 55, 250);
  for (const [i, channel] of replays.entries()) {
    const cycle = [180, 540, 240][i];
    const before = onAirAt(channel, now);
    const after = onAirAt(channel, now + 12000);
    assert.equal(after.elapsed, before.elapsed + 12);
    assert.equal(after.time, [407.25, 196.25, 857.25][i]);
    assert.deepEqual(onAirAt(channel, now + cycle * 1000), before);
    for (const offset of [-1, 0, 1, cycle * 1000 - 1]) {
      const { elapsed, from, time, to } = onAirAt(channel, now + offset);
      assert.ok(0 <= elapsed && elapsed < cycle && from <= time && time < to);
    }
  }
});

test("T-346-1 책상 용품 방송은 녹화 끝에서 처음으로 돌아가고 소개하는 상품이 시각에 따라 바뀐다", () => {
  const [desk] = demoChannels;
  assert.equal(desk.own, deskVideo);
  const at = (seconds: number) => introducing(desk, seconds).product;
  const [keyboard, mouse, wristRest] = deskProducts;
  assert.equal(at(0), keyboard);
  assert.equal(at(36.19), keyboard);
  assert.equal(at(36.2), mouse);
  assert.equal(at(54.2), wristRest);
  assert.equal(at(86.9), wristRest);
  assert.equal(onAirAt(desk, 86999).time, 86.999);
  assert.equal(onAirAt(desk, 87000).time, 0);
  const asset = (path: string) =>
    readFileSync(new URL(`../../public${path}`, import.meta.url));
  const video = asset(deskVideo.src);
  assert.ok(video.indexOf("moov") < video.indexOf("mdat"));
  assert.ok(video.includes("soun"));
  for (const { image } of deskProducts) {
    assert.equal(asset(image).readUInt16BE(0), 0xffd8, image);
  }
});
