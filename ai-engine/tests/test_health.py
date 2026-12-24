import unittest

from app.main import app, health


class HealthTest(unittest.TestCase):
    def test_returns_ok(self) -> None:
        self.assertEqual(health(), {"status": "ok", "service": "ai-engine"})

    def test_keeps_paths_used_by_deploy(self) -> None:
        paths = {getattr(route, "path", "") for route in app.routes}
        self.assertLessEqual({"/health", "/stt-health"}, paths)


if __name__ == "__main__":
    unittest.main()
