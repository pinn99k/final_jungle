import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import {
  demoChapters,
  demoDuration,
  demoProducts,
  demoVideo,
  replayAt,
  sceneAt,
  scenes,
} from "./demoTimeline.ts";

test("T-304-1 시연 목차에서 쓰는 녹화본과 상품 사진을 함께 배포한다", () => {
  // public 경로를 문자열로 참조하므로 파일이 빠져도 빌드는 통과한다.
  const asset = (path: string) =>
    readFileSync(new URL(`../../public${path}`, import.meta.url));
  const video = asset(demoVideo);
  assert.equal(video.toString("ascii", 4, 8), "ftyp");
  // 전체 영상을 받기 전에 시각을 탐색할 수 있도록 색인(moov)이 앞에 있어야 한다.
  const index = video.indexOf("moov");
  assert.ok(index > 0 && index < video.indexOf("mdat"));
  for (const { image } of demoProducts) {
    assert.equal(asset(image).readUInt16BE(0), 0xffd8, image);
  }
});

test("T-304-1 상품별 주제에 반복 설명도 빠짐없이 시각순으로 남는다", () => {
  assert.equal(scenes.length, 45);
  assert.deepEqual(
    demoChapters.map(({ topics }) => topics.length),
    [4, 6, 5],
  );
  const grouped = demoChapters.flatMap(({ product, topics }) =>
    topics.flatMap(([topic, times]) => {
      assert.ok(topic.trim());
      assert.ok(
        times.every((row) => row.product === product && row.topic === topic),
      );
      return times;
    }),
  );
  assert.deepEqual(
    grouped.sort((a, b) => a.at - b.at),
    scenes,
  );
  const scents = demoChapters[1].topics.find(([name]) => name === "향 종류");
  assert.deepEqual(
    scents?.[1].map(({ at }) => at),
    [87.14, 140.36, 259.32, 440.56, 510.2],
  );
});

test("T-304-1 모든 장면이 영상 안에 있고 최대 3초 앞당겨도 고른 상품을 보여 준다", () => {
  let previous = -1;
  for (const row of scenes) {
    assert.ok(
      previous < row.at && row.at < row.until && row.until <= demoDuration,
    );
    assert.ok(
      0 <= row.seek &&
        row.seek <= row.at &&
        Math.round((row.at - row.seek) * 1000) <= 3000,
    );
    assert.equal(sceneAt(row.seek, row), row);
    assert.equal(sceneAt(row.at), row);
    assert.notEqual(sceneAt(row.until), row);
    previous = row.at;
  }
  assert.equal(sceneAt(16)?.topic, "세트 소개");
  assert.equal(sceneAt(16, scenes[1])?.topic, "성분");
  assert.equal(sceneAt(12.34, scenes[1])?.topic, "세트 소개");
});

test("T-304-1 상품 전환과 설명 종료 시각부터 이전 상품을 걷는다", () => {
  const [set, soap, toothpaste] = demoProducts;
  assert.equal(sceneAt(399.19)?.product, soap);
  assert.equal(sceneAt(399.2)?.product, set);
  assert.equal(sceneAt(706.74)?.product, toothpaste);
  assert.equal(sceneAt(1032.24)?.product, set);
  for (const second of [0, 12.33, 30.2, 60, 697.8, 1040.86, demoDuration]) {
    assert.equal(sceneAt(second), undefined);
  }
});

test("T-304-1 같은 상품의 설명 사이에는 표지만 유지하고 구매할 장면은 비운다", () => {
  const [set, soap, toothpaste] = demoProducts;
  for (const [index, row] of scenes.entries()) {
    const next = scenes[index + 1];
    if (!next || row.until >= next.seek) continue;
    const gap = replayAt(row.until);
    assert.equal(gap.active, undefined);
    assert.equal(gap.next, next);
    assert.equal(gap.cover, row.product === next.product ? row.product : set);
  }
  assert.equal(replayAt(112.5).cover, soap);
  assert.equal(replayAt(740).cover, toothpaste);
  assert.equal(replayAt(0).cover, set);
  assert.equal(replayAt(demoDuration).next, undefined);
  assert.equal(replayAt(demoDuration).active, undefined);
});

test("T-304-1 목차에서 앞당겨 재생할 때 고른 장면과 표지가 일치한다", () => {
  for (const scene of scenes) {
    const { active, cover, next } = replayAt(scene.seek, scene);
    assert.equal(active, scene);
    assert.equal(cover, scene.product);
    assert.equal(next, undefined);
  }
});
