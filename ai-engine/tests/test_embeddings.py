import unittest
from unittest.mock import patch

import numpy as np
from pydantic import ValidationError

from app import embeddings
from app.embeddings import MODEL, EmbeddingRequest
from app.main import app


class FakeEmbedder:
    """진짜 모델은 570MB라 시험에서 열지 않는다."""

    def embed(self, texts: list[str]) -> np.ndarray:
        return np.array([[len(text), 0.5] for text in texts], dtype=np.float32)


class EmbeddingsTest(unittest.TestCase):
    def test_returns_vectors_in_order(self) -> None:
        """T-71 말마다 숫자 묶음을 순서대로 주고, 어느 모델의 것인지 알린다."""
        with patch.object(embeddings, "load_embedder", return_value=FakeEmbedder()):
            answer = embeddings.embeddings(EmbeddingRequest(texts=["바디클렌저", "니트"]))
        self.assertEqual(answer.model, MODEL)
        self.assertEqual(answer.vectors, [[5.0, 0.5], [2.0, 0.5]])

    def test_empty_request_opens_model(self) -> None:
        """T-71 빈 요청에는 모델을 미리 열고 이름만 준다."""
        with patch.object(embeddings, "load_embedder", return_value=FakeEmbedder()) as load:
            answer = embeddings.embeddings(EmbeddingRequest(texts=[]))
        load.assert_called_once()
        self.assertEqual((answer.model, answer.vectors), (MODEL, []))

    def test_missing_model_is_503(self) -> None:
        """T-71 모델을 열지 못하면 503이고 서버는 그대로 돈다."""
        with patch.object(embeddings, "load_embedder", side_effect=FileNotFoundError):
            with self.assertRaises(embeddings.HTTPException) as failure:
                embeddings.embeddings(EmbeddingRequest(texts=["니트"]))
        self.assertEqual(failure.exception.status_code, 503)

    def test_rejects_too_much(self) -> None:
        """T-71 한 번에 64개, 말 하나에 100자까지만 받는다."""
        for texts in (["니트"] * 65, ["가" * 101], [""]):
            with self.assertRaises(ValidationError):
                EmbeddingRequest(texts=texts)

    def test_path_used_by_backend(self) -> None:
        self.assertIn("/embeddings", app.openapi()["paths"])


if __name__ == "__main__":
    unittest.main()
