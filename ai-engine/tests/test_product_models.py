import base64
import io
import json
import struct
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import numpy as np
from fastapi import HTTPException
from PIL import Image, ImageDraw
from pydantic import ValidationError

from app import product_models as api
from app.main import app
from app.product_mesh import glb, surface


def _sample() -> bytes:
    # 네모난 물체 하나로 실제 정점, 법선, 색, 인덱스 블록을 모두 만든다.
    field = np.zeros((5, 5, 5), dtype=np.float32)
    field[1:4, 1:3, 2:4] = 20
    points, triangles = surface(field, 10)
    return glb(points, triangles, np.ones_like(points))


class SilhouetteTest(unittest.TestCase):
    def test_three_and_four_photos(self) -> None:
        """T-318-14 가중치 없이 JPEG의 윤곽과 색으로 크기 제한 안의 GLB를 만든다."""
        image = Image.new("RGB", (96, 128), "white")

        def photo() -> str:
            raw = io.BytesIO()
            image.save(raw, format="JPEG")
            return base64.b64encode(raw.getvalue()).decode()

        blank = photo()
        with self.assertRaises(HTTPException) as invalid:
            api.product_models(api.Photos(images=[blank] * 3, silhouette=True))
        self.assertEqual(invalid.exception.status_code, 422)
        ImageDraw.Draw(image).ellipse((15, 10, 81, 118), fill="orange")
        front = photo()
        image = Image.new("RGB", (96, 128), "white")
        ImageDraw.Draw(image).ellipse((26, 10, 70, 118), fill="blue")
        side = photo()
        for images in ([front, side, front], [front, front, side, side]):
            with patch.object(api, "_generate") as nerf:
                result = api.product_models(api.Photos(images=images, silhouette=True))
                nerf.assert_not_called()
            data = base64.b64decode(result.model, validate=True)
            self.assertEqual(data[:4], b"glTF")
            self.assertEqual(struct.unpack_from("<I", data, 8)[0], len(data))
            self.assertLessEqual(len(data), api.MAX_BYTES)
            size = struct.unpack_from("<I", data, 12)[0]
            self.assertGreater(json.loads(data[20 : 20 + size])["accessors"][0]["count"], 100)


class ProductModelStartupTest(unittest.IsolatedAsyncioTestCase):
    async def test_first_preview_after_startup(self) -> None:
        """T-319-28 준비 단계에서 가중치만 열고 첫 상품은 요청이 왔을 때 처리한다."""
        engine = Mock()
        engine.reconstruct.return_value = _sample()
        photos = [b"\xff\xd8\xff" + bytes([i]) for i in range(4)]
        request = api.Photos(images=[base64.b64encode(p).decode() for p in photos])
        weights = Path(__file__)
        with (
            patch.dict("sys.modules", {"app.instant_nerf": engine}),
            patch.object(api, "WEIGHTS", weights),
        ):
            async with app.router.lifespan_context(app):
                engine.load_model.assert_called_once_with(weights)
                engine.reconstruct.assert_not_called()
                response = api.product_models(request)
                engine.reconstruct.assert_called_once_with(photos, weights)
                self.assertEqual(base64.b64decode(response.model), _sample())

    async def test_optional_weights(self) -> None:
        """T-319-28 모델 미설치나 사전 준비 실패가 다른 기능의 기동을 막지 않는다."""
        engine = Mock()
        with patch.dict("sys.modules", {"app.instant_nerf": engine}):
            with patch.object(api, "WEIGHTS", Path("not-installed.test")):
                async with app.router.lifespan_context(app):
                    engine.load_model.assert_not_called()
            engine.load_model.side_effect = ValueError("private path")
            with (
                patch.object(api, "WEIGHTS", Path(__file__)),
                self.assertLogs(api.log, "WARNING") as logs,
            ):
                async with app.router.lifespan_context(app):
                    engine.load_model.assert_called_once()
                    engine.reconstruct.assert_not_called()
            self.assertNotIn("private path", str(logs.output))


class ProductModelsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.images = [b"\xff\xd8\xff" + label for label in (b"front", b"side", b"back")]
        self.request = api.Photos(images=[base64.b64encode(p).decode() for p in self.images])

    def test_order_and_binary(self) -> None:
        """T-319-4 세 방향을 순서대로 한 번에 보내고 파일 하나를 돌려받는다."""
        self.assertIn("/product-models", app.openapi()["paths"])
        generated = _sample()
        with patch.object(api, "_generate", return_value=generated) as run:
            data = api.product_models(self.request)
            run.assert_called_once_with(self.images)
        result = base64.b64decode(data.model, validate=True)
        self.assertEqual(result, generated)
        magic, version, size, length, kind = struct.unpack_from("<4sIII4s", result)
        self.assertEqual((magic, version, size, kind), (b"glTF", 2, len(result), b"JSON"))
        header = json.loads(result[20 : 20 + length])
        self.assertEqual(header["buffers"], [{"byteLength": size - length - 28}])
        self.assertEqual([a["count"] for a in header["accessors"]][:3], [34] * 3)
        self.assertEqual(header["accessors"][3]["componentType"], 5123)
        self.assertNotIn("images", header)

    def test_four_views(self) -> None:
        """T-319-26 네 사진을 순서대로 전달하며 마지막 사진도 검증한다."""
        images = [b"\xff\xd8\xff" + label for label in (b"front", b"back", b"left", b"right")]
        encoded = [base64.b64encode(p).decode() for p in images]
        with patch.object(api, "_generate", return_value=_sample()) as run:
            api.product_models(api.Photos(images=encoded))
            with self.assertRaises(HTTPException) as failure:
                api.product_models(api.Photos(images=[*encoded[:3], "!"]))
            self.assertEqual(failure.exception.status_code, 422)
            run.assert_called_once_with(images)

    def test_bad_images(self) -> None:
        """T-319-4 잘못된 개수, 크기, 인코딩은 추론 전에 거절한다."""
        for n in (0, 2, 5):
            with self.assertRaises(ValidationError):
                api.Photos(images=["x"] * n)
        with patch.object(api, "_generate") as run:
            for bad in ("!", "YWJj", "a" * (api.MAX_BYTES * 2)):
                req = api.Photos(images=[bad, *self.request.images[1:]])
                with self.assertRaises(HTTPException) as failure:
                    api.product_models(req)
                self.assertEqual(failure.exception.status_code, 422)
            run.assert_not_called()

    def test_missing_or_busy(self) -> None:
        """T-319-4 모델 부재, 동시 요청, 복원 실패 뒤에도 다음 요청을 받는다."""
        with patch.object(api, "WEIGHTS", Path("not-installed.test")):
            with self.assertRaises(HTTPException) as missing:
                api.product_models(self.request)
        self.assertEqual(missing.exception.status_code, 503)
        with api._running, self.assertRaises(HTTPException) as busy:
            api.product_models(self.request)
        self.assertEqual(busy.exception.status_code, 503)
        with patch.object(
            api,
            "_generate",
            side_effect=[
                api.InvalidPhoto(),
                RuntimeError(),
                b"bad",
                b"glTF" + bytes(api.MAX_BYTES),
                _sample(),
            ],
        ):
            for expected in (422, 503, 503, 503):
                with self.assertRaises(HTTPException) as failure:
                    api.product_models(self.request)
                self.assertEqual(failure.exception.status_code, expected)
            self.assertTrue(api.product_models(self.request).model)

    def test_invalid_geometry(self) -> None:
        """T-319-4 빈 표면이나 숫자가 아닌 위치는 파일을 만들지 않는다."""
        with self.assertRaises(ValueError):
            surface(np.zeros((4, 4, 4)), 10)
        with self.assertRaises(ValueError):
            glb(np.full((3, 3), np.nan), np.array([[0, 1, 2]]), np.ones((3, 3)))
