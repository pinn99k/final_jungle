"""밀도 격자에서 등밀도면을 추출하고 색이 있는 GLB 한 개로 묶는다."""

import json
from itertools import product
from struct import pack

import numpy as np


def surface(field: np.ndarray, level: float) -> tuple[np.ndarray, np.ndarray]:
    # 경계의 바깥은 빈 공간이다. 표면을 가로지르는 칸마다 정점을 하나 만든다.
    values = np.pad(field, 1) - level
    inside = values > 0
    corners = [
        tuple(slice(i, i + s - 1) for i, s in zip(c, values.shape, strict=True))
        for c in product((0, 1), repeat=3)
    ]
    crossing = np.logical_or.reduce([inside[c] != inside[corners[0]] for c in corners[1:]])
    cells = np.argwhere(crossing).astype(np.int32)
    if not len(cells):
        raise ValueError("상품 표면을 찾지 못했습니다.")
    ids = np.full(crossing.shape, -1, dtype=np.int32)
    ids[crossing] = np.arange(len(cells))
    points = np.zeros_like(cells, dtype=np.float32)
    counts = np.zeros(len(cells), dtype=np.int32)
    quads = []
    axes = np.eye(3, dtype=np.int32)
    for axis in range(3):
        step, right, up = np.roll(axes, -axis, axis=0)
        for u, v in product((0, 1), repeat=2):
            start = cells + u * right + v * up
            a = values[tuple(start.T)]
            b = values[tuple((start + step).T)]
            hit = (a > 0) != (b > 0)
            fraction = a[hit] / (a[hit] - b[hit])
            points[hit] += start[hit] + fraction[:, None] * step
            counts[hit] += 1
            if u == v == 0:
                # 네 칸이 공유하는 모서리는 한 번만 잇고, 바깥을 향하게 감는다.
                edge = start[hit]
                around = [edge, edge - right, edge - right - up, edge - up]
                quad = np.stack([ids[tuple(c.T)] for c in around], axis=1)
                reverse = a[hit] <= 0
                quad[reverse] = quad[reverse, ::-1]
                quads.append(quad)
    points /= counts[:, None]
    faces = np.concatenate(quads)[:, [0, 1, 2, 0, 2, 3]].reshape(-1, 3)
    return (points - 1) * (2 / (len(field) - 1)) - 1, faces


def glb(points: np.ndarray, faces: np.ndarray, colors: np.ndarray) -> bytes:
    if not (
        0 < len(points) <= 65535
        and faces.size
        and faces.min() >= 0
        and faces.max() < len(points)
        and np.isfinite(points).all()
        and np.isfinite(colors).all()
    ):
        raise ValueError("정점 또는 삼각형이 올바르지 않습니다.")
    a, b, c = points[faces].transpose(1, 0, 2)
    cross = np.cross(b - a, c - a)
    normals = np.zeros_like(points)
    for column in faces.T:
        np.add.at(normals, column, cross)
    length = np.linalg.norm(normals, axis=1)
    normals /= np.maximum(length[:, None], 1e-12)
    normals[length < 1e-12] = [0, 1, 0]
    # glTF 정점 색은 선형 색 공간이다. 불투명도를 포함해 정점마다 4바이트를 쓴다.
    rgb = np.where(colors < 0.04045, colors / 12.92, ((colors + 0.055) / 1.055) ** 2.4)
    rgba = np.rint(np.column_stack((rgb, np.ones(len(rgb)))) * 255).clip(0, 255).astype("u1")
    binary = bytearray()
    views = []
    accessors = []

    def append(data: np.ndarray, kind: str, dtype: int) -> None:
        index = len(views)
        views.append(
            dict(
                buffer=0,
                byteOffset=len(binary),
                byteLength=data.nbytes,
                target=34963 if kind == "SCALAR" else 34962,
            )
        )
        accessors.append(dict(bufferView=index, componentType=dtype, count=len(data), type=kind))
        binary.extend(data.tobytes())
        binary.extend(bytes(-len(binary) % 4))

    append(points.astype("<f4"), "VEC3", 5126)
    accessors[0].update(min=points.min(axis=0).tolist(), max=points.max(axis=0).tolist())
    append(normals.astype("<f4"), "VEC3", 5126)
    append(rgba, "VEC4", 5121)
    accessors[2]["normalized"] = True
    append(faces.ravel().astype("<u2"), "SCALAR", 5123)
    primitive = dict(attributes=dict(POSITION=0, NORMAL=1, COLOR_0=2), indices=3, material=0)
    material = dict(
        doubleSided=True, pbrMetallicRoughness=dict(metallicFactor=0, roughnessFactor=0.86)
    )
    document = dict(
        asset=dict(version="2.0", generator="SALGU"),
        scene=0,
        scenes=[dict(nodes=[0])],
        nodes=[dict(mesh=0)],
        meshes=[dict(primitives=[primitive])],
        materials=[material],
        buffers=[dict(byteLength=len(binary))],
        bufferViews=views,
        accessors=accessors,
    )
    header = json.dumps(document, separators=(",", ":"), allow_nan=False).encode()
    header += b" " * (-len(header) % 4)
    size = 28 + len(header) + len(binary)
    return (
        pack("<4sIII4s", b"glTF", 2, size, len(header), b"JSON")
        + header
        + pack("<I4s", len(binary), b"BIN\x00")
        + binary
    )
