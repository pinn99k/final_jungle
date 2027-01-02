"""TencentARC InstantMesh의 공개 instant_nerf_large.ckpt를 읽는 CPU 추론기.

https://huggingface.co/TencentARC/InstantMesh/blob/main/instant_nerf_large.ckpt
사진에서 얻은 특징을 함께 처리한다. 시점 합성 모델과 공식 렌더러는 사용하지 않는다.
"""

import hashlib
import io
import math
import os
from functools import lru_cache
from pathlib import Path

import numpy as np
import torch
from PIL import Image, ImageOps
from torch import Tensor
from torch.nn import functional as F

from app.photo_fusion import crop as crop_view
from app.photo_fusion import refine
from app.product_mesh import glb, surface
from app.product_models import MAX_BYTES, InvalidPhoto

CHECKSUM = "530a344ea9b856e012492b9644ab73532ddf7c06d548f60c489e49a528322fb9"
IMAGE_SIZE = 320


def _read(raw: bytes) -> np.ndarray:
    try:
        with Image.open(io.BytesIO(raw), formats=["JPEG"]) as image:
            if max(image.size) > 1200 or min(image.size) < 16:
                raise InvalidPhoto
            rgb = np.asarray(ImageOps.exif_transpose(image).convert("RGB"), dtype=np.float32) / 255
    except (OSError, Image.DecompressionBombError, ValueError) as error:
        raise InvalidPhoto from error
    return rgb


def _crop(rgb: np.ndarray) -> Tensor:
    # 밝은 단색 바탕에서 물체의 범위를 맞춘다. 가장자리의 고립된 점은 제외한다.
    mask = rgb.min(axis=-1) < 0.93
    mask &= (mask.sum(axis=1) > 5)[:, None] & (mask.sum(axis=0) > 5)[None, :]
    rows, cols = np.nonzero(mask)
    if not len(rows):
        raise InvalidPhoto
    region = np.s_[rows.min() : rows.max() + 1, cols.min() : cols.max() + 1]
    cropped = np.where(mask[region][..., None], rgb[region], 1.0)
    return torch.from_numpy(cropped).permute(2, 0, 1)


def _photos(crops: list[Tensor]) -> Tensor:
    h0, w0 = crops[0].shape[1:]
    batch = torch.ones(len(crops), 3, IMAGE_SIZE, IMAGE_SIZE)
    for i, crop in enumerate(crops):
        h, w = crop.shape[1:]
        # 같은 상품이 사진마다 다른 배율로 찍혀도 정면 높이에 맞춘다.
        scale = min(0.79 * IMAGE_SIZE * h0 / max(h0, w0) / h, 0.87 * IMAGE_SIZE / max(h, w))
        height, width = max(1, round(h * scale)), max(1, round(w * scale))
        top, left = (IMAGE_SIZE - height) // 2, (IMAGE_SIZE - width) // 2
        resized = F.interpolate(
            crop[None], (height, width), mode="bicubic", align_corners=False, antialias=True
        )
        batch[i, :, top : top + height, left : left + width] = resized[0].clamp(0, 1)
    mean = torch.tensor([0.485, 0.456, 0.406])[:, None, None]
    std = torch.tensor([0.229, 0.224, 0.225])[:, None, None]
    return (batch - mean) / std


def _camera(yaw: int, pitch: int) -> list[float]:
    # 촬영 정보가 없는 등록 사진에 쓸 근사 자세다. 위쪽은 +Z, 정면은 +X다.
    a, e = math.radians(yaw), math.radians(pitch)
    ca, sa, ce, se = math.cos(a), math.sin(a), math.cos(e), math.sin(e)
    focus = 0.5 / math.tan(math.radians(15))
    return [
        -sa,
        -se * ca,
        ce * ca,
        4 * ce * ca,
        ca,
        -se * sa,
        ce * sa,
        4 * ce * sa,
        0,
        ce,
        se,
        4 * se,
        focus,
        focus,
        0.5,
        0.5,
    ]


def _attention(q: Tensor, k: Tensor, v: Tensor) -> Tensor:
    def heads(x: Tensor) -> Tensor:
        return x.unflatten(-1, (-1, 64)).transpose(1, 2)

    mixed = F.scaled_dot_product_attention(heads(q), heads(k), heads(v))
    return mixed.transpose(1, 2).reshape_as(q)


class InstantNeRF:
    def __init__(self, path: Path) -> None:
        with path.open("rb") as file:
            if hashlib.file_digest(file, "sha256").hexdigest() != CHECKSUM:
                raise ValueError("InstantNeRF Large 파일이 일치하지 않습니다.")
        params = torch.load(str(path), map_location="cpu", weights_only=True, mmap=True)[
            "state_dict"
        ]
        self.weights = {
            key.removeprefix("lrm_generator."): v
            for key, v in params.items()
            if key.startswith("lrm_generator.")
        }

    def linear(self, x: Tensor, layer: str) -> Tensor:
        return F.linear(x, self.weights[layer + ".weight"], self.weights.get(layer + ".bias"))

    def norm(self, x: Tensor, layer: str, eps: float = 1e-5) -> Tensor:
        return F.layer_norm(
            x,
            (x.size(-1),),
            self.weights[layer + ".weight"],
            self.weights.get(layer + ".bias"),
            eps,
        )

    def encode(self, batch: Tensor) -> Tensor:
        # 세 장은 정면·측면·후면, 네 장은 정면·후면·왼쪽·오른쪽 순서로 받는다.
        front, side, back = _camera(0, 6), _camera(-90, 4), _camera(180, 2)
        poses = torch.tensor(
            [front, back, _camera(90, 4), side] if batch.shape[0] == 4 else [front, side, back]
        )
        camera = F.silu(self.linear(poses, "encoder.camera_embedder.0"))
        camera = F.silu(self.linear(camera, "encoder.camera_embedder.2"))
        emb = "encoder.model.embeddings."
        patch = emb + "patch_embeddings.projection"
        tiles = F.conv2d(
            batch, self.weights[patch + ".weight"], self.weights[patch + ".bias"], stride=16
        )
        positions = self.weights[emb + "position_embeddings"]
        grid = positions[:, 1:].transpose(1, 2).reshape(1, 768, 14, 14)
        grid = F.interpolate(grid, scale_factor=20.1 / 14, mode="bicubic", align_corners=False)
        start = self.weights[emb + "cls_token"] + positions[:, :1]
        x = torch.cat(
            (start.expand(batch.shape[0], -1, -1), (tiles + grid).flatten(2).transpose(1, 2)), dim=1
        )
        for i in range(12):
            prefix = f"encoder.model.encoder.layer.{i}."
            bias, gain, bias2, gain2 = self.linear(camera, prefix + "adaLN_modulation.1")[
                :, None
            ].chunk(4, -1)
            y = self.norm(x, prefix + "layernorm_before", 1e-12) * (1 + gain) + bias
            qkv = [
                self.linear(y, prefix + "attention.attention." + k)
                for k in ("query", "key", "value")
            ]
            x = x + self.linear(_attention(*qkv), prefix + "attention.output.dense")
            y = self.norm(x, prefix + "layernorm_after", 1e-12) * (1 + gain2) + bias2
            x = x + self.linear(
                F.gelu(self.linear(y, prefix + "intermediate.dense")), prefix + "output.dense"
            )
        # 한 시점당 401개 특징을 모아 다음 단계가 입력 방향을 모두 참조한다.
        return self.norm(x, "encoder.model.layernorm", 1e-12).reshape(1, -1, 768)

    def planes(self, tokens: Tensor) -> Tensor:
        x = self.weights["transformer.pos_embed"]
        for i in range(16):
            layer = f"transformer.layers.{i}."
            cross = layer + "cross_attn."
            q = F.linear(self.norm(x, layer + "norm1"), self.weights[cross + "q_proj_weight"])
            k = F.linear(tokens, self.weights[cross + "k_proj_weight"])
            v = F.linear(tokens, self.weights[cross + "v_proj_weight"])
            x = x + self.linear(_attention(q, k, v), cross + "out_proj")
            att = layer + "self_attn."
            qkv = F.linear(self.norm(x, layer + "norm2"), self.weights[att + "in_proj_weight"])
            x = x + self.linear(_attention(*qkv.chunk(3, -1)), att + "out_proj")
            hidden = F.gelu(self.linear(self.norm(x, layer + "norm3"), layer + "mlp.0"))
            x = x + self.linear(hidden, layer + "mlp.3")
        tiles = self.norm(x, "transformer.norm").reshape(3, 32, 32, 1024).permute(0, 3, 1, 2)
        return F.conv_transpose2d(
            tiles.contiguous(),
            self.weights["transformer.deconv.weight"],
            self.weights["transformer.deconv.bias"],
            stride=2,
        )

    def sample(self, planes: Tensor, points: Tensor) -> Tensor:
        # 가중치가 학습한 평면 순서는 XY, XZ, ZY다. 각 점의 세 특징을 이어 붙인다.
        xy, xz, zy = points[:, [0, 1]], points[:, [0, 2]], points[:, [2, 1]]
        coords = torch.stack((xy, xz, zy)).unsqueeze(1)
        features = F.grid_sample(planes, coords, align_corners=False).flatten(0, 2).T
        for layer in (0, 2, 4):
            features = F.relu(self.linear(features, f"synthesizer.decoder.net.{layer}"))
        return self.linear(features, "synthesizer.decoder.net.6")


@lru_cache(maxsize=1)
def load_model(path: Path) -> InstantNeRF:
    return InstantNeRF(path)


@torch.inference_mode()
def reconstruct(images: list[bytes], path: Path) -> bytes:
    # 다른 시연 작업에 CPU를 남기면서, 요청을 처리하는 스레드의 병렬 계산 수를 제한한다.
    torch.set_num_threads(min(4, max(1, (os.cpu_count() or 2) // 2)))
    views = [crop_view(_read(raw)) for raw in images] if len(images) == 4 else []
    batch = _photos(
        [torch.from_numpy(rgb).permute(2, 0, 1) for rgb, _ in views]
        if views
        else [_crop(_read(raw)) for raw in images]
    )
    net = load_model(path)
    planes = net.planes(net.encode(batch))
    # 3차원 격자 전체의 중간 특징을 한꺼번에 메모리에 두지 않는다.
    size = 112
    axis = torch.linspace(-1, 1, size)
    volume = torch.empty((size, size, size))
    # 모든 단면이 공유하는 두 축은 한 번만 만들고, 첫 번째 좌표만 갱신한다.
    points = torch.empty((size * size, 3))
    points[:, 1:] = torch.cartesian_prod(axis, axis)
    for i in range(size):
        points[:, 0] = axis[i]
        samples = net.sample(planes, points)
        volume[i] = F.softplus(samples[:, 0] - 1).view(size, size)
    if not torch.isfinite(volume).all():
        raise ValueError("유효하지 않은 밀도입니다.")
    if views:
        restored = refine(views, volume.numpy())
        if restored is not None:
            return restored
    # 등록 한도보다 크면 같은 밀도를 한 단계 성긴 격자에서 다시 읽는다.
    for grid in (size, 88, 64):
        field = (
            volume
            if grid == size
            else F.interpolate(volume[None, None], size=grid, mode="trilinear", align_corners=True)[
                0, 0
            ]
        )
        vertices, faces = surface(field.numpy(), 10)
        if vertices.nbytes * 2 + len(vertices) * 4 + faces.size * 2 + 2048 > MAX_BYTES:
            continue
        chunks = torch.from_numpy(vertices).split(8192)
        rgb = torch.cat([net.sample(planes, chunk)[:, 1:].sigmoid() for chunk in chunks])
        return glb(vertices[:, [1, 2, 0]], faces, rgb.numpy())
    raise ValueError("3D를 등록할 수 있는 크기로 줄이지 못했습니다.")
