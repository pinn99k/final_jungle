import assert from "node:assert/strict";
import { test } from "node:test";
import {
  attachedModel,
  decodePreview,
  MAX_MODEL_BYTES,
  MAX_DRACO_BYTES,
  readModel,
  readProductModel,
} from "./model.ts";

import { sample } from "./sampleModel.ts";

test("T-319-9 미리보기 중심을 맞춰도 등록할 3D 파일은 그대로다", async () => {
  const original = sample();
  const { file, mesh } = decodePreview(
    Buffer.from(original).toString("base64"),
  );
  assert.equal(file.type, "model/gltf-binary");
  assert.deepEqual(await file.arrayBuffer(), original);
  assert.deepEqual([...mesh.positions], [-1, -1, 0, 1, -1, 0, 0, 1, 0]);
  assert.deepEqual([...mesh.triangles], [0, 1, 2]);
  assert.deepEqual(readProductModel(original), mesh);
});

test("T-319-11 고정밀 압축본 선택 시 미압축 파일과 크기 초과 파일을 거른다", async () => {
  await assert.rejects(attachedModel(new File([sample()], "원본.glb")));
  await assert.rejects(
    attachedModel(new File([new ArrayBuffer(MAX_DRACO_BYTES + 1)], "초과.glb")),
  );
  await assert.rejects(
    attachedModel(new File([sample({ uri: "remote.bin" })], "외부.glb")),
  );
});

test("T-319-9 잘린 파일과 크기 제한 초과, 외부 파일 참조를 거부한다", () => {
  assert.throws(() => readModel(sample().slice(0, -4)));
  assert.throws(() => readModel(new ArrayBuffer(MAX_MODEL_BYTES + 1)));
  assert.throws(() => decodePreview("!!!"));
  assert.throws(() => readModel(sample({ uri: "external.bin" })));
});

test("T-319-9 범위를 벗어난 인덱스와 오프셋, 잘못된 좌표를 거부한다", () => {
  assert.throws(() => readModel(sample({ index: 3 })));
  assert.throws(() => readModel(sample({ offset: 4 })));
  assert.throws(() => readModel(sample({ x: NaN })));
});
