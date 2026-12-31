// 꼭짓점 셋과 삼각형 하나. 인덱스 뒤 두 바이트는 GLB의 네 바이트 정렬용이다.
export function sample({
  uri,
  index = 2,
  x = 0,
  offset = 0,
}: { uri?: string; index?: number; x?: number; offset?: number } = {}) {
  const attributes = { POSITION: 0, NORMAL: 1, COLOR_0: 2 };
  const json = JSON.stringify({
    asset: { version: "2.0" },
    buffers: [{ byteLength: 92, uri }],
    meshes: [{ primitives: [{ attributes, indices: 3 }] }],
    accessors: [
      { componentType: 5126, type: "VEC3" },
      { componentType: 5126, type: "VEC3" },
      { componentType: 5121, type: "VEC4", normalized: true },
      { componentType: 5123, type: "SCALAR" },
    ].map((a, i) => ({ ...a, bufferView: i, count: 3 })),
    bufferViews: [
      [offset, 36],
      [36, 36],
      [72, 12],
      [84, 6],
    ].map(([byteOffset, byteLength]) => ({
      buffer: 0,
      byteOffset,
      byteLength,
    })),
  });
  const length = Math.ceil(json.length / 4) * 4;
  const bytes = new ArrayBuffer(length + 28 + 92);
  new Uint32Array(bytes, 0, 5).set([
    0x46546c67,
    2,
    bytes.byteLength,
    length,
    0x4e4f534a,
  ]);
  new Uint8Array(bytes, 20, length).set(
    new TextEncoder().encode(json.padEnd(length)),
  );
  new Uint32Array(bytes, 20 + length, 2).set([92, 0x004e4942]);
  new Float32Array(bytes, 28 + length, 9).set([x, 0, 0, 2, 0, 0, 1, 2, 0]);
  new Float32Array(bytes, 28 + length + 36, 9).set([0, 0, 1, 0, 0, 1, 0, 0, 1]);
  new Uint8Array(bytes, 28 + length + 72, 12).fill(255);
  new Uint16Array(bytes, 28 + length + 84, 3).set([0, 1, index]);
  return bytes;
}
