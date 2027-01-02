import json
import struct
import unittest

import numpy as np

from app.photo_fusion import _colors, _join_diagonals, _pair, crop, foreground, refine
from app.product_mesh import surface
from app.product_models import MAX_BYTES, InvalidPhoto


class PhotoFusionTest(unittest.TestCase):
    def test_light_interior(self) -> None:
        """T-319-27 테두리에서 닿지 않는 흰 소재와 옅은 색을 보존한다."""
        image = np.ones((90, 80, 3), dtype=np.float32)
        with self.assertRaises(InvalidPhoto):
            crop(image)
        image[10:80, 20:60] = 0.18
        image[20:70, 24:55] = 1
        image[26:40, 30:46] = [1.0, 0.97, 0.94]
        mask = foreground(image)
        self.assertTrue(mask[30, 35])
        self.assertTrue(mask[55, 34])
        self.assertFalse(mask[5, 34])
        self.assertEqual(crop(image)[0].shape, (70, 40, 3))

    def test_inconsistent_views(self) -> None:
        """T-319-27 반대편 윤곽이 다르면 원래 방식으로 복원하도록 돌려보낸다."""
        front = np.zeros((60, 60, 3), dtype=np.float32)
        side = front[:, :25]
        self.assertIsNone(_pair(crop(front), crop(side), 96))
        self.assertIsNone(refine([crop(front), crop(side)] * 2, np.zeros((16, 16, 16))))

    def test_diagonal_contact(self) -> None:
        """T-319-29 대각선으로 맞닿은 두 표면을 한 모서리에 네 면이 모이지 않게 잇는다."""
        for axis in range(3):
            field = np.full((4, 4, 4), -0.3, np.float32)
            grid = np.moveaxis(field, axis, 0)
            grid[1, 1, 1] = grid[1, 2, 2] = 0.2
            grid[1, 1, 2] = -0.03
            _join_diagonals(field)
            self.assertGreater(grid[1, 1, 2], 0)
            self.assertLess(grid[1, 2, 1], 0)
            _, faces = surface(field + 1, 1)
            sides = np.stack([faces, np.roll(faces, 1, 1)], axis=2).reshape(-1, 2)
            _, counts = np.unique(np.sort(sides, axis=1), axis=0, return_counts=True)
            self.assertTrue((counts == 2).all())

    def test_left_right_orientation(self) -> None:
        """T-319-29 왼쪽은 +X에서 -Z, 오른쪽은 -X에서 +Z로 원본을 읽는다."""
        plain = np.full((120, 60, 3), 0.12, dtype=np.float32)
        left, right = plain.copy(), plain.copy()
        left[:, :30] = [0.95, 0.05, 0.05]
        right[:, 30:] = [0.05, 0.05, 0.95]
        views = [crop(raw) for raw in (plain, plain, left, right)]
        points = np.array([[x, 0, z] for x in (0.2, -0.2) for z in (0.08, -0.08)], np.float32)
        normals = np.zeros_like(points)
        normals[:, 0] = np.sign(points[:, 0])
        colors = _colors(views, points, normals)
        self.assertGreater(colors[0, 0], 0.85)
        self.assertGreater(colors[2, 2], 0.85)
        self.assertLess(float(colors[1::2].max()), 0.2)

    def test_occluded_color(self) -> None:
        """T-319-29 가려진 안쪽 표면에 바깥쪽 장식의 색을 다시 찍지 않는다."""
        plain = np.full((120, 60, 3), 0.12, dtype=np.float32)
        bright = np.full_like(plain, 0.94)
        views = [crop(raw) for raw in (plain, plain, bright, plain)]
        points = np.array([[0.25, 0, 0.02], [0.10, 0, 0.02]], np.float32)
        colors = _colors(views, points, np.array([[1, 0, 0]] * 2, np.float32))
        self.assertGreater(colors[0, 0], 0.85)
        self.assertLess(colors[1, 0], 0.2)

    def test_repair_and_color(self) -> None:
        """T-319-27 허리 밀도가 끊긴 상품을 잇고 앞뒤 색을 구분한다."""
        front = np.zeros((96, 30, 3), dtype=np.float32)
        front[..., 0] = 0.85
        back = front[..., ::-1].copy()
        side = front[:, :20].copy()
        side[:] = 0.3
        volume = np.zeros((32, 32, 32), dtype=np.float32)
        volume[12:20, 11:21, 2:30] = 16
        volume[:, :, 13:19] = 0
        result = refine([crop(raw) for raw in (front, back, side, side)], volume)
        self.assertIsNotNone(result)
        self.assertLessEqual(len(result), MAX_BYTES)
        length = struct.unpack_from("<I", result, 12)[0]
        header = json.loads(result[20 : 20 + length])
        start = 28 + length
        count = header["accessors"][0]["count"]
        xyz = np.frombuffer(result, "<f4", count * 3, start).reshape(-1, 3)
        colors = np.frombuffer(result, "u1", count * 4, start + count * 24).reshape(-1, 4)
        middle = (np.abs(xyz[:, 1]) < 0.03) & (np.abs(xyz[:, 0]) < 0.025)
        for sign, channel in [(1, 0), (-1, 2)]:
            hit = middle & (xyz[:, 2] * sign > 0)
            self.assertTrue(hit.any())
            self.assertGreater(float(colors[hit, channel].mean()), 120)
