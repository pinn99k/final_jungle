import unittest
from unittest.mock import patch

from pydantic import ValidationError

from app import tag_suggestions
from app.main import app
from app.tag_suggestions import FakeChooser, Suggestion, TagAnswer, TagQuestion

TOTE = TagQuestion(
    kind="가방",
    text="클래식 토트백\n겉감 가죽",
    tags=["가죽", "방수", "출근용"],
    guessable=["출근용"],
)


class BrokenChooser:
    def choose(self, question: TagQuestion) -> TagAnswer:
        raise TimeoutError


class TagSuggestionsTest(unittest.TestCase):
    def test_fake_answers_without_model(self) -> None:
        """T-123 가짜 모드는 모델을 부르지 않고 약속한 모양으로 답한다."""
        with patch.object(tag_suggestions, "load_chooser", return_value=FakeChooser()):
            answer = tag_suggestions.tag_suggestions(TOTE)
        self.assertEqual(
            answer.tags,
            [Suggestion(tag="가죽", evidence="가죽"), Suggestion(tag="출근용", evidence=None)],
        )

    def test_failure_is_503(self) -> None:
        """T-124 켜지 않았거나 모델이 답하지 못하면 503이다. 백엔드는 사전으로 찾은 것만 준다."""
        for chooser in (None, BrokenChooser()):
            with patch.object(tag_suggestions, "load_chooser", return_value=chooser):
                with self.assertRaises(tag_suggestions.HTTPException) as failure:
                    tag_suggestions.tag_suggestions(TOTE)
            self.assertEqual(failure.exception.status_code, 503)

    def test_failure_does_not_log_product(self) -> None:
        """T-124 실패해도 상품 글을 로그에 남기지 않는다."""
        with patch.object(tag_suggestions, "load_chooser", return_value=BrokenChooser()):
            with self.assertLogs("uvicorn.error") as logs:
                with self.assertRaises(tag_suggestions.HTTPException):
                    tag_suggestions.tag_suggestions(TOTE)
        self.assertNotIn("토트백", "".join(logs.output))

    def test_rejects_wrong_answer(self) -> None:
        """T-123 네 개를 고르거나 같은 태그를 두 번 고른 답은 쓰지 않는다."""
        one = {"tag": "가죽", "evidence": None}
        for tags in ([one, one], [{"tag": f"태그{i}", "evidence": None} for i in range(4)]):
            with self.assertRaises(ValidationError):
                TagAnswer.model_validate({"tags": tags})

    def test_instructions_do_not_change_by_product(self) -> None:
        other = TOTE.model_copy(update={"text": "롱 패딩", "kind": "패딩"})
        self.assertEqual(tag_suggestions.instructions(TOTE), tag_suggestions.instructions(other))
        self.assertIn("롱 패딩", tag_suggestions.product(other))

    def test_path_used_by_backend(self) -> None:
        self.assertIn("/tag-suggestions", app.openapi()["paths"])


if __name__ == "__main__":
    unittest.main()
