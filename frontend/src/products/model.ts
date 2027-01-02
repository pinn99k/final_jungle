export const MAX_MODEL_BYTES = 1024 * 1024;
export const MAX_DRACO_BYTES = 8 * MAX_MODEL_BYTES;

function check(ok: boolean) {
  if (!ok) throw new Error("상품 3D 형식이 맞지 않아요.");
}

function container(bytes: ArrayBuffer) {
  const view = new DataView(bytes);
  const word = (offset: number) => view.getUint32(offset, true);
  check(bytes.byteLength >= 28 && bytes.byteLength <= MAX_DRACO_BYTES);
  check(
    word(0) === 0x46546c67 && word(4) === 2 && word(8) === bytes.byteLength,
  );
  const length = word(12);
  const start = 28 + length;
  check(
    length <= 8192 &&
      length % 4 === 0 &&
      start < bytes.byteLength &&
      word(16) === 0x4e4f534a,
  );
  const size = bytes.byteLength - start;
  check(word(start - 8) === size && word(start - 4) === 0x004e4942);
  const gltf = JSON.parse(
    new TextDecoder().decode(new Uint8Array(bytes, 20, length)),
  );
  return { gltf, start, size };
}

// 로컬에서 고른 파일도 미리보기 전에 외부 참조와 지나치게 큰 메시를 거른다.
function dracoModel(
  bytes: ArrayBuffer,
  { gltf, start, size }: ReturnType<typeof container>,
) {
  const { buffers, meshes, accessors, bufferViews, images, nodes, scenes } =
    gltf;
  const extension = "KHR_draco_mesh_compression";
  const primitive = meshes[0].primitives[0];
  check(
    gltf.asset.version === "2.0" &&
      gltf.extensionsRequired.includes(extension) &&
      gltf.extensionsUsed.every(
        (s: string) => s === extension || s === "KHR_mesh_quantization",
      ) &&
      buffers.length === 1 &&
      buffers[0].byteLength === size &&
      !("uri" in buffers[0]) &&
      scenes.length === 1 &&
      scenes[0].nodes.length === 1 &&
      nodes.length === 1 &&
      nodes[0].mesh === 0 &&
      !nodes[0].children &&
      !gltf.animations &&
      !gltf.skins &&
      meshes.length === 1 &&
      meshes[0].primitives.length === 1 &&
      !primitive.targets &&
      primitive.extensions[extension].bufferView === 0 &&
      primitive.indices === 0 &&
      primitive.attributes.POSITION === 1 &&
      gltf.materials.length === 1 &&
      bufferViews.length === 4 &&
      images.length === 3 &&
      accessors.length === 5,
  );
  const vertices: number = accessors[1].count;
  const indices: number = accessors[0].count;
  check(
    Number.isInteger(vertices) &&
      vertices >= 3 &&
      vertices <= 600_000 &&
      Number.isInteger(indices) &&
      indices > 0 &&
      indices <= 3_600_000 &&
      indices % 3 === 0,
  );
  for (const a of accessors)
    check(
      !a.sparse &&
        !("bufferView" in a) &&
        a.count === (a === accessors[0] ? indices : vertices),
    );
  let offset = 0;
  for (const block of bufferViews) {
    check(
      block.buffer === 0 &&
        block.byteOffset === offset &&
        Number.isInteger(block.byteLength) &&
        block.byteLength > 0,
    );
    offset += Math.ceil(block.byteLength / 4) * 4;
  }
  check(
    offset === size &&
      new TextDecoder().decode(new Uint8Array(bytes, start, 5)) === "DRACO",
  );
  for (const [i, image] of images.entries()) {
    check(
      !("uri" in image) &&
        image.bufferView === i + 1 &&
        ["image/jpeg", "image/png"].includes(image.mimeType),
    );
  }
  return { draco: bytes, vertices, indices };
}

export async function attachedModel(file: File) {
  check(file.size <= MAX_DRACO_BYTES);
  const bytes = await file.arrayBuffer();
  const mesh = dracoModel(bytes, container(bytes));
  // 사용자가 나중에 디스크의 파일을 바꿔도 검수한 바이트만 전송한다.
  return { file: new Blob([bytes], { type: "model/gltf-binary" }), mesh };
}

export function readProductModel(bytes: ArrayBuffer) {
  const data = container(bytes);
  return data.gltf.extensionsRequired
    ? dracoModel(bytes, data)
    : readModel(bytes);
}

// 사진으로 만든 정점 색상 모델은 기존 1 MiB 제한과 렌더러를 유지한다.
export function readModel(bytes: ArrayBuffer) {
  check(bytes.byteLength <= MAX_MODEL_BYTES);
  const { gltf, start, size } = container(bytes);
  const { buffers, meshes, accessors, bufferViews } = gltf;
  check(
    gltf.asset.version === "2.0" &&
      !gltf.images &&
      !gltf.textures &&
      !gltf.extensionsRequired,
  );
  check(
    buffers.length === 1 &&
      buffers[0].byteLength === size &&
      !("uri" in buffers[0]),
  );
  check(meshes.length === 1 && meshes[0].primitives.length === 1);
  const { attributes, indices, mode = 4 } = meshes[0].primitives[0];
  check(
    mode === 4 &&
      indices === 3 &&
      attributes.POSITION === 0 &&
      attributes.NORMAL === 1 &&
      attributes.COLOR_0 === 2,
  );
  check(accessors.length === 4 && bufferViews.length === 4);
  const count = accessors[0].count;
  const indexCount = accessors[3].count;
  check(Number.isInteger(count) && count >= 3 && count < 65535);
  check(Number.isInteger(indexCount) && indexCount > 0 && indexCount % 3 === 0);
  let offset = 0;
  function block(
    i: number,
    type: string,
    component: number,
    n: number,
    width: number,
  ) {
    const a = accessors[i],
      b = bufferViews[i];
    check(
      a.type === type &&
        a.componentType === component &&
        a.count === n &&
        a.bufferView === i,
    );
    check(!a.byteOffset && !a.sparse && !b.byteStride && b.buffer === 0);
    check((b.byteOffset ?? 0) === offset && b.byteLength === n * width);
    const at = start + offset;
    offset += b.byteLength;
    check(offset <= size);
    return at;
  }
  const positions = new Float32Array(
    bytes,
    block(0, "VEC3", 5126, count, 12),
    3 * count,
  );
  const normals = new Float32Array(
    bytes,
    block(1, "VEC3", 5126, count, 12),
    3 * count,
  );
  const colors = new Uint8Array(
    bytes,
    block(2, "VEC4", 5121, count, 4),
    4 * count,
  );
  const triangles = new Uint16Array(
    bytes,
    block(3, "SCALAR", 5123, indexCount, 2),
    indexCount,
  );
  check(Math.ceil(offset / 4) * 4 === size && accessors[2].normalized === true);
  check(
    normals.every((x) => Math.abs(x) <= 1.001) &&
      triangles.every((i) => i < count),
  );
  const low = [Infinity, Infinity, Infinity],
    high = [-Infinity, -Infinity, -Infinity];
  for (let i = 0; i < positions.length; i++) {
    const x = positions[i],
      k = i % 3;
    check(Number.isFinite(x));
    low[k] = Math.min(low[k], x);
    high[k] = Math.max(high[k], x);
  }
  // 저장할 바이트는 그대로 두고 표시할 좌표만 상품 중심에 맞춘다.
  const centered = positions.map((x, i) => x - (low[i % 3] + high[i % 3]) / 2);
  const height = high[1] - low[1];
  let radius = 0;
  for (let i = 0; i < centered.length; i += 3)
    radius = Math.max(radius, Math.hypot(centered[i], centered[i + 2]));
  check(radius > 0 && height > 0);
  return { positions: centered, normals, colors, triangles, height, radius };
}

export type ProductMesh = ReturnType<typeof readModel>;
export type ProductModel = ReturnType<typeof readProductModel>;

export function decodePreview(model: string) {
  check(
    typeof model === "string" &&
      model.length <= 4 * Math.ceil(MAX_MODEL_BYTES / 3),
  );
  const bytes = Uint8Array.from(atob(model), (c) => c.charCodeAt(0)).buffer;
  return {
    mesh: readModel(bytes),
    file: new Blob([bytes], { type: "model/gltf-binary" }),
  };
}
