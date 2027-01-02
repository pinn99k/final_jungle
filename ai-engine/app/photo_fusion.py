"""네 방향 사진의 윤곽과 색을 같은 상품 좌표로 옮긴다."""

import io

import numpy as np
from PIL import Image, ImageOps

from app.product_mesh import glb, surface
from app.product_models import MAX_BYTES, InvalidPhoto


def read_photo(raw: bytes) -> np.ndarray:
    try:
        with Image.open(io.BytesIO(raw), formats=["JPEG"]) as image:
            if max(image.size) > 1200 or min(image.size) < 16:
                raise InvalidPhoto
            rgb = np.asarray(ImageOps.exif_transpose(image).convert("RGB"), dtype=np.float32) / 255
    except (OSError, Image.DecompressionBombError, ValueError) as error:
        raise InvalidPhoto from error
    return rgb


def foreground(rgb: np.ndarray) -> np.ndarray:
    # 흰 옷과 밝은 피부까지 지우지 않도록 가장자리에서 연결된 바탕만 걷어 낸다.
    near_white = rgb.min(axis=2) >= 244 / 255
    # 가는 윤곽선의 JPEG 틈을 막은 뒤 바깥에서 가로 구간 단위로 전파한다.
    padded = np.pad(near_white, 1, constant_values=True)
    free = np.logical_and.reduce(
        [padded[i : i + len(rgb), j : j + rgb.shape[1]] for i in range(3) for j in range(3)]
    )
    h, w = free.shape
    reached = np.zeros_like(free)
    work = [(0, 0, w), (h - 1, 0, w)]
    work.extend((row, col, col + 1) for col in (0, w - 1) for row in range(1, h - 1))
    while work:
        y, left, right = work.pop()
        part = free[y, left:right] & ~reached[y, left:right]
        if not part.any():
            continue
        starts = np.flatnonzero(part & ~np.r_[False, part[:-1]]) + left
        stop = np.flatnonzero(~free[y])
        for x in starts:
            idx = np.searchsorted(stop, x)
            lo = stop[idx - 1] + 1 if idx else 0
            hi = stop[idx] if idx < len(stop) else w
            reached[y, lo:hi] = True
            if y:
                work.append((y - 1, lo, hi))
            if y + 1 < h:
                work.append((y + 1, lo, hi))
    outer = np.pad(reached, 1)
    outer = np.logical_or.reduce([outer[i : i + h, j : j + w] for i in range(3) for j in range(3)])
    mask = ~(outer & near_white)
    mask &= (mask.sum(axis=1) > 5)[:, None] & (mask.sum(axis=0) > 5)[None, :]
    return mask


def crop(rgb: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    mask = foreground(rgb)
    rows, cols = np.nonzero(mask)
    if not len(rows):
        raise InvalidPhoto
    rect = np.s_[rows.min() : rows.max() + 1, cols.min() : cols.max() + 1]
    return np.where(mask[rect][..., None], rgb[rect], 1.0), mask[rect]


View = tuple[np.ndarray, np.ndarray]


def _aligned(view: View, height: int, width: int, flip: bool) -> np.ndarray:
    # 원근 차이가 작고 네 장 모두 상품 전체를 담은 경우에만 윤곽을 결합한다.
    mask = view[1]
    h, w = mask.shape
    x = np.floor(((np.arange(width) + 0.5 - width / 2) / height) * h + w / 2).astype(int)
    y = np.floor((np.arange(height) + 0.5) * h / height).astype(int)
    photo = mask[y[:, None], x.clip(0, w - 1)] & (x >= 0) & (x < w)
    return photo[:, ::-1] if flip else photo


def _pair(a: View, b: View, height: int) -> np.ndarray | None:
    width = int(np.ceil(max(m.shape[1] / len(m) for _, m in (a, b)) * height)) + 4
    if width > 220:
        return None
    front = _aligned(a, height, width, False)
    back = _aligned(b, height, width, True)
    union = front | back
    if not union.any() or (front & back).sum() < 0.78 * union.sum():
        return None
    # 한 칸 너비의 틈은 양쪽 사진의 경계 오차일 수 있다.
    union[:, 1:-1] |= union[:, :-2] & union[:, 2:]
    return union[::-1]


def _sections(mask: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    # 각 행의 떨어진 구간을 따로 읽어 두 다리 사이 같은 여백을 유지한다.
    x = np.arange(mask.shape[1], dtype=np.float32)
    left = np.maximum.accumulate(np.where(mask, -1, x), axis=1) + 0.5
    right = np.minimum.accumulate(np.where(mask, mask.shape[1], x)[:, ::-1], axis=1)[:, ::-1] - 0.5
    radius = np.maximum(0.5, (right - left) / 2)
    return (left + right) / 2, radius


def _join_diagonals(field: np.ndarray) -> None:
    # 대각선으로만 닿은 두 칸을 그대로 추출하면 한 모서리에 네 면이 붙는다.
    # 경계에 더 가까운 빈 칸을 잇고 다른 축에서 새로 생긴 접점도 확인한다.
    for _ in range(3):
        changed = False
        for axis in range(3):
            grid = np.moveaxis(field, axis, 0)
            inside = grid > 0
            a, b = inside[:, :-1, :-1], inside[:, :-1, 1:]
            c, d = inside[:, 1:, :-1], inside[:, 1:, 1:]
            hit = (a == d) & (b == c) & (a != b)
            if not hit.any():
                continue
            changed = True
            layer, row, col = np.nonzero(hit)
            upper = col + a[hit]
            lower = col + b[hit]
            take_lower = grid[layer, row + 1, lower] > grid[layer, row, upper]
            grid[layer, row + take_lower, np.where(take_lower, lower, upper)] = 0.01
        if not changed:
            break


def _shape(
    front: np.ndarray, side: np.ndarray, volume: np.ndarray | None
) -> tuple[np.ndarray, np.ndarray]:
    h, w = front.shape
    depth = side.shape[1]
    cx, rx = _sections(front)
    cz, rz = _sections(side)
    x = np.arange(w, dtype=np.float32)[:, None, None]
    z = np.arange(depth, dtype=np.float32)[None, None, :]
    # 가로로 나뉜 부품의 깊이를 따로 제한한다. 서로 붙는 지점에서 두께가
    # 급변하지 않도록 위아래 단면에서 점진적으로 넓어지게 한다.
    splits = (front[:, 1:] & ~front[:, :-1]).sum(axis=1)
    cap = rx * np.where(splits[:, None] > 2, 0.86, 2.7)
    reach = max(1, round(h * 0.07))
    padded = np.pad(np.where(front, cap, np.inf), ((reach, reach), (0, 0)), constant_values=np.inf)
    limit = np.minimum.reduce(
        [padded[i : i + h] + 0.24 * abs(i - reach) for i in range(2 * reach + 1)]
    )
    r = np.minimum(rz[None, :, :], limit.T[:, :, None].astype(np.float32))
    horizontal = (x - cx.T[:, :, None]) / rx.T[:, :, None]
    lateral = (z - cz[None, :, :]) / r
    hull = 1.0 - abs(horizontal) ** 2.75 - abs(lateral) ** 2.75
    # AI 밀도로 표면의 굴곡을 보정하되 밝은 부분에서 밀도가 낮아도 표면을 잇는다.
    field = hull
    if volume is not None:
        dense = np.nonzero(volume > 10)
        if not len(dense[0]):
            raise ValueError("빈 밀도 격자입니다.")
        lo, hi = np.percentile(dense[2], [0.1, 99.9])

        def coords(n: int, middle: float) -> np.ndarray:
            return (
                np.rint((np.arange(n) - (n - 1) / 2) * (hi - lo) / h + middle)
                .astype(int)
                .clip(0, len(volume) - 1)
            )

        mid = (len(volume) - 1) / 2
        density = volume[
            np.ix_(coords(depth, mid), coords(w, mid), coords(h, (lo + hi) / 2))
        ].transpose(1, 2, 0)
        field = hull + 0.065 * np.tanh((density - 10) / 10)
    field = np.where(front.T[:, :, None] & side[None, :, :], field, -0.25)
    # 경계 근처의 격자 계단을 줄인 뒤 기존 표면 추출기를 그대로 사용한다.
    field = field.clip(-0.35, 0.35)
    for d in (0, 1, 2):
        pad = [(0, 0)] * 3
        pad[d] = (1, 1)
        shifted = np.pad(field, pad, constant_values=-0.35)
        field = 0.6 * field + 0.2 * (
            np.take(shifted, range(field.shape[d]), axis=d)
            + np.take(shifted, range(2, field.shape[d] + 2), axis=d)
        )
    _join_diagonals(field)
    pts, faces = surface(field + 1, 1)
    pts = ((pts + 1) * ((w - 1) / 2) - (np.array([w, h, depth], dtype=np.float32) - 1) / 2) / h
    # 완만한 곡면에서 한 격자만큼 들쑥날쑥한 표면을 이웃 꼭짓점으로 다듬는다.
    for strength in (0.54, 0.5, 0.48, 0.35, 0.3):
        sums = np.zeros_like(pts)
        np.add.at(sums, faces.ravel(), pts[np.roll(faces, -1, axis=1).ravel()])
        counts = np.bincount(faces.ravel(), minlength=len(pts))
        pts += strength * (sums / np.maximum(counts[:, None], 1) - pts)
    return pts, faces


def _normals(p: np.ndarray, f: np.ndarray) -> np.ndarray:
    a, b, c = p[f].transpose(1, 0, 2)
    n = np.zeros_like(p)
    areas = np.cross(b - a, c - a)
    for col in f.T:
        np.add.at(n, col, areas)
    return n / np.maximum(1e-10, np.linalg.norm(n, axis=1, keepdims=True))


def _interior(mask: np.ndarray) -> np.ndarray:
    # 밝은 바탕과 섞인 경계 픽셀을 빼되 폭이 좁은 상품의 색은 남긴다.
    inside = mask.copy()
    inside[:, 1:-1] &= mask[:, 2:] & mask[:, :-2]
    inside[:, [0, -1]] = False
    for _ in range(max(1, len(mask) // 300)):
        pad = np.pad(inside, 1)
        smaller = inside & pad[:-2, 1:-1] & pad[2:, 1:-1] & pad[1:-1, :-2] & pad[1:-1, 2:]
        if not smaller.any():
            break
        inside = smaller
    return np.flatnonzero(inside if inside.any() else mask)


def _hidden(y: np.ndarray, u: np.ndarray, depth: np.ndarray) -> np.ndarray:
    # 같은 사진 좌표에 앞선 표면이 있으면 뒤에 손이나 장식이 다시 찍히지 않게 한다.
    vbin = np.rint(y * 96).astype(int)
    ubin = np.rint(u * 96).astype(int)
    stride = int(np.ptp(ubin)) + 3
    index = (vbin - vbin.min() + 1) * stride + (ubin - ubin.min() + 1)
    top = np.full(index.max() + stride + 1, -np.inf, dtype=np.float32)
    np.maximum.at(top, index, depth)
    nearest = np.maximum.reduce([top[index + offset] for offset in (-stride, -1, 0, 1, stride)])
    return nearest - depth > 0.038


def _colors(views: list[View], p: np.ndarray, n: np.ndarray) -> np.ndarray:
    x, y, z = p.T
    nx, _, nz = n.T
    result = np.zeros_like(p)
    weights = np.zeros(len(p), dtype=np.float32)
    for view, ((rgb, mask), u, cosine, depth) in enumerate(
        zip(views, (x, -x, -z, z), (nz, -nz, nx, -nx), (z, -z, x, -x), strict=True)
    ):
        h, w = mask.shape
        row = (h - 1) / 2 - y * h
        col = (w - 1) / 2 + u * h
        if view >= 2:
            # 정면을 향한 굴곡은 옆 사진 안쪽으로 보정해 두 시점의 무늬가 겹치지 않게 한다.
            col -= u * h * 0.24 * np.clip(nz, 0, 1)
        rr = row.round().astype(int).clip(0, h - 1)
        cc = col.round().astype(int).clip(0, w - 1)
        samples = _interior(mask)
        if not len(samples):
            continue
        target = rr * w + cc
        at = np.searchsorted(samples, target)
        lo = samples[np.maximum(0, at - 1)]
        hi = samples[np.minimum(len(samples) - 1, at)]
        pixel = np.where(target - lo <= hi - target, lo, hi)
        color = rgb.reshape(-1, 3)[pixel]
        weight = np.maximum(cosine, 0) ** 4 + (depth >= 0) * 0.002 + 1e-8
        if view < 2:
            weight += 0.018 * (cosine > 0)
        else:
            # 정면 경계의 어두운 색이 더 밝은 측면을 덮지 않게 보이는 면만 보정한다.
            previous = result / np.maximum(weights[:, None], 1e-10)
            contrast = color.max(axis=1) - previous.max(axis=1)
            light = np.clip((contrast - 0.13) / 0.23, 0, 1)
            weight *= np.where(_hidden(y, u, depth), 0, 0.82)
            weight *= 1 + 26 * light**2 * (nz > 0) * (cosine > 0)
            weight *= np.clip((0.94 - nz) * 3.5, 0.05, 1)
            weight *= np.where(contrast < -0.24, 0.20, 1.0)
        weight *= np.where(np.abs(pixel - target) > h * 0.018, 0.001, 1.0)
        result += weight[:, None] * color
        weights += weight
    return result / np.maximum(1e-12, weights[:, None])


def _split(faces: np.ndarray, indices: np.ndarray) -> np.ndarray:
    # 공유 모서리를 양쪽 면에서 같이 쪼개야 확대해도 실금이 생기지 않는다.
    count = (indices >= 0).sum(axis=1)
    parts = [faces[count == 0]]
    for n in (1, 2, 3):
        select = count == n
        f = faces[select]
        edges = indices[select]
        if n != 3:
            shift = edges.argmax(1) if n == 1 else (edges.argmin(1) + 1) % 3
            order = (shift[:, None] + np.arange(3)) % 3
            f = np.take_along_axis(f, order, 1)
            edges = np.take_along_axis(edges, order, 1)
        a, b, c = f.T
        i, j, k = edges.T
        if n == 1:
            children = [(a, i, c), (i, b, c)]
        elif n == 2:
            children = [(a, i, c), (i, j, c), (i, b, j)]
        else:
            children = [(a, i, k), (b, j, i), (c, k, j), (i, j, k)]
        parts.extend(np.column_stack(tri) for tri in children)
    return np.concatenate(parts).astype(np.int32)


def _detail(views: list[View], p: np.ndarray, f: np.ndarray) -> bytes:
    n = _normals(p, f)
    c = _colors(views, p, n)
    # 한 점을 넣으면 정점 28바이트와 삼각형 두 개의 인덱스 12바이트가 늘어난다.
    # 고정된 파일 크기 안에서 선, 눈, 무늬처럼 색 오차가 큰 곳에 정점을 더 쓴다.
    for fraction in (0.54, 0.65, 1.0):
        room = int((MAX_BYTES - 2048 - len(p) * 28 - f.size * 2) // 40 * fraction)
        if room <= 0:
            break
        pairs = np.stack((f, np.roll(f, -1, axis=1)), axis=2)
        keys = pairs.min(axis=2).astype(np.int64) * len(p) + pairs.max(axis=2)
        unique, inverse = np.unique(keys, return_inverse=True)
        a, b = np.divmod(unique, len(p))
        mid = (p[a] + p[b]) / 2
        direction = (n[a] + n[b]) / 2
        colors = _colors(views, mid, direction)
        delta = np.linalg.norm(colors - (c[a] + c[b]) / 2, axis=1)
        contrast = np.linalg.norm(c[a] - c[b], axis=1)
        length = np.linalg.norm(p[a] - p[b], axis=1)
        score = length * (delta + 0.38 * contrast)
        chosen = np.argsort(-score)[:room]
        chosen = chosen[score[chosen] > 0.00014]
        if not len(chosen):
            break
        ids = np.full(len(unique), -1, dtype=np.int32)
        ids[chosen] = len(p) + np.arange(len(chosen))
        f = _split(f, ids[inverse.reshape(f.shape)])
        p = np.vstack([p, mid[chosen]])
        n = np.vstack([n, direction[chosen]])
        c = np.vstack([c, colors[chosen]])
    return glb(p, f, c)


def refine(views: list[View], volume: np.ndarray | None) -> bytes | None:
    # 앞뒤, 좌우 쌍의 윤곽이 맞지 않으면 기존 밀도 기반 결과를 그대로 쓴다.
    # 방송 준비는 큰 밀도 격자를 만들지 않고 낮은 해상도부터 사용한다.
    for h in (128, 114, 96, 76, 60, 46) if volume is not None else (60, 46, 32):
        front = _pair(views[0], views[1], h)
        side = _pair(views[3], views[2], h)
        if front is None or side is None:
            return None
        if min(front.shape[1], side.shape[1]) < 8:
            return None
        if volume is None and front.shape[1] * side.shape[1] * h > 600_000:
            continue
        p, f = _shape(front, side, volume)
        if len(p) * 28 + f.size * 2 + 2048 < MAX_BYTES * 0.62:
            return _detail(views, p, f)
    return None


def silhouette(images: list[bytes]) -> bytes:
    views = [crop(read_photo(raw)) for raw in images]
    if len(views) == 3:
        # 세 장은 정면·오른쪽·후면 순서다. 보이지 않는 왼쪽은 반대편에서 추정한다.
        front, (rgb, mask), back = views
        views = [front, back, (rgb[:, ::-1], mask[:, ::-1]), (rgb, mask)]
    model = refine(views, None)
    if model is None:
        raise InvalidPhoto
    return model
