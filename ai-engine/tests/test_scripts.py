import os
import unittest
from unittest.mock import Mock, patch

from pydantic import ValidationError

from app import scripts
from app.main import app
from app.scripts import Material, Script, Story

MATERIAL = Material.model_validate(
    {
        "title": "겨울 옷",
        "company": "포근상점",
        "products": [
            {
                "id": 7,
                "name": "덕다운 롱패딩",
                "kind": "패딩",
                "price": 129000,
                "description": None,
                "features": [
                    {"label": "색상", "value": "블랙"},
                    {"label": "두께", "value": "보통"},
                ],
                "notices": [],
                "blanks": [{"label": "방수", "choices": ["안 돼요", "생활 방수"]}],
            }
        ],
        "trends": [
            {"say": "패딩 검색이 7일 동안 84번 있었어요.", "source": "SALGU 검색", "url": None}
        ],
        "answers": [
            {"id": "q1", "productId": 7, "question": "모자를 뗄 수 있나요?", "answer": "네"},
            {"id": "q2", "productId": None, "question": "언제 보내 주시나요?", "answer": None},
        ],
    }
)


class ScriptsTest(unittest.TestCase):
    def setUp(self) -> None:
        scripts.load_writer.cache_clear()

    def test_fake_writer(self) -> None:
        """T-322-17 가짜 모드는 돈을 쓰지 않고, 받은 상품과 답으로 약속한 모양의 답을 준다."""
        with patch.dict(os.environ, {"SCRIPT_WRITER": "fake"}):
            asked = scripts.ask(MATERIAL).model_dump(by_alias=True)
            written = scripts.write(MATERIAL).model_dump(by_alias=True)
        self.assertEqual([each["productId"] for each in asked["questions"]], [7])
        self.assertEqual([each["must"] for each in written["stories"]], [["ai"], ["price"], []])
        self.assertEqual([each["facts"] for each in written["stories"]], [[], ["p7.price"], ["q1"]])
        self.assertEqual([each["event"] for each in written["events"]], ["SOLD_OUT", "LOW_STOCK"])

    def test_no_writer_is_503(self) -> None:
        """T-322-17 모델을 고르지 않은 서버는 503이고, 백엔드가 기본 대본을 준다."""
        with patch.dict(os.environ):
            os.environ.pop("SCRIPT_WRITER", None)
            for call in (scripts.ask, scripts.write):
                with self.assertRaises(scripts.HTTPException) as failure:
                    call(MATERIAL)
                self.assertEqual(failure.exception.status_code, 503)

    def test_failure_is_502(self) -> None:
        """T-322-20 모델이 쓰지 못하면 502이고, 백엔드가 다시 시킨다."""
        broken = Mock()
        broken.write.side_effect = scripts.WriterFailure("하루 상한에 닿음")
        with patch.object(scripts, "load_writer", return_value=broken):
            with self.assertRaises(scripts.HTTPException) as failure:
                scripts.write(MATERIAL)
        self.assertEqual(failure.exception.status_code, 502)

    def test_rejects_wrong_shape(self) -> None:
        """T-322-17 빈 말, 모르는 꼭 할 말, 이야기 없는 대본은 약속한 모양이 아니다."""
        right = {
            "product_id": 7,
            "topic": "가격",
            "must": ["price"],
            "facts": [],
            "when": ["처음 꺼낼 때"],
            "examples": ["{가격}이에요."],
        }
        Story.model_validate(right)
        for wrong in ({"must": ["sale"]}, {"examples": []}, {"examples": [" "]}, {"when": []}):
            with self.assertRaises(ValidationError):
                Story.model_validate(right | wrong)
        with self.assertRaises(ValidationError):
            Script(plan="순서대로", order=[], worries=[], stories=[], events=[])

    def test_paths_used_by_backend(self) -> None:
        paths = app.openapi()["paths"]
        self.assertIn("/scripts", paths)
        self.assertIn("/scripts/questions", paths)


if __name__ == "__main__":
    unittest.main()
