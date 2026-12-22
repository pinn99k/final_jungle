"""TCOMUSE AI Engine 최소 Hello World 헬스 서버 (ADR-0005, ADR-0009)."""

import json
import os
from http.server import BaseHTTPRequestHandler, HTTPServer


def build_health_payload() -> dict[str, str]:
    """헬스체크 응답 페이로드를 생성한다."""
    return {"status": "ok", "service": "ai-engine"}


class HealthHandler(BaseHTTPRequestHandler):
    """ALB 및 컨테이너 헬스체크(`/stt-health`, `/health`) 요청을 처리한다."""

    def do_GET(self) -> None:
        if self.path not in ("/health", "/stt-health"):
            self.send_response(404)
            self.end_headers()
            return

        body = json.dumps(build_health_payload()).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def run_server() -> None:
    """AI Engine 헬스 서버를 시작한다."""
    port = int(os.environ.get("AI_ENGINE_PORT", "8000"))
    server = HTTPServer(("0.0.0.0", port), HealthHandler)
    server.serve_forever()


if __name__ == "__main__":
    run_server()
