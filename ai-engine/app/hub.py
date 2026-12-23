"""서버가 켜져 있는 동안 함께 쓰는 것: 설정과 결과 전송. 음성 연결과 방송은 다음 PR에서 더한다."""

import os
from dataclasses import dataclass, field
from typing import Self

from redis import Redis

from .events import STREAM
from .outbox import Outbox, connect


@dataclass
class Settings:
    redis_host: str = "127.0.0.1"
    redis_port: int = 6379
    redis_password: str = field(default="", repr=False)
    redis_ssl: bool = False

    @classmethod
    def from_env(cls) -> Self:
        """빈 값은 안 적은 것과 같다."""

        def get(name: str, default: object) -> str:
            return os.environ.get(name) or str(default)

        ssl = get("REDIS_SSL_ENABLED", "false").lower()
        if ssl not in ("true", "false"):
            raise ValueError("REDIS_SSL_ENABLED는 true 또는 false이다")
        return cls(
            redis_host=get("REDIS_HOST", cls.redis_host),
            redis_port=int(get("REDIS_PORT", cls.redis_port)),
            redis_password=get("REDIS_PASSWORD", ""),
            redis_ssl=ssl == "true",
        )


class Hub:
    def __init__(self, settings: Settings, redis: Redis | None = None) -> None:
        self.redis = redis or connect(
            settings.redis_host,
            settings.redis_port,
            settings.redis_password,
            settings.redis_ssl,
        )
        self.outbox = Outbox(self.redis, STREAM)

    def health(self) -> dict[str, object]:
        return {"queued": len(self.outbox.q), "dropped": self.outbox.dropped}

    def close(self) -> None:
        self.outbox.close()
