"""AI Engine 헬스 페이로드 단위 테스트."""

import unittest

from app.main import build_health_payload


class HealthPayloadTest(unittest.TestCase):
    def test_build_health_payload_returns_ok(self) -> None:
        payload = build_health_payload()
        self.assertEqual(payload, {"status": "ok", "service": "ai-engine"})


if __name__ == "__main__":
    unittest.main()
