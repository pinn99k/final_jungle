"""돈이 나가는 AI 호출의 하루 상한. 서버를 다시 켜면 처음부터 센다."""

import logging
from collections.abc import Callable
from datetime import UTC, date, datetime, timedelta
from threading import Lock

log = logging.getLogger("uvicorn.error")

KOREA = timedelta(hours=9)


def korean_day() -> date:
    return (datetime.now(UTC) + KOREA).date()


class OverBudget(Exception):
    """오늘 쓸 돈이 남지 않았다."""


class DailyBudget:
    """부르기 전에 가장 많이 나올 값을 먼저 빼 두고, 답이 오면 실제 값으로 고친다.

    답이 오지 않은 호출에도 요금이 붙을 수 있다. 그래서 빼 둔 값을 돌려주지 않는다.
    """

    def __init__(self, limit_usd: float, today: Callable[[], date] = korean_day) -> None:
        self._limit = limit_usd
        self._today = today
        self._day = today()
        self._spent = 0.0
        self._lock = Lock()

    def reserve(self, most_usd: float) -> date:
        """상한을 넘으면 OverBudget. 돌려준 날짜는 settle에 그대로 넘긴다."""
        with self._lock:
            day = self._today()
            if day != self._day:
                self._day, self._spent = day, 0.0
            if self._spent + most_usd > self._limit:
                raise OverBudget(f"오늘 ${self._spent:.2f}, 상한 ${self._limit:.2f}")
            self._spent += most_usd
            return day

    def settle(self, day: date, reserved_usd: float, actual_usd: float) -> None:
        with self._lock:
            # 자정을 넘겨 끝난 호출은 이미 새로 센 날과 상관없다.
            if day == self._day:
                self._spent += actual_usd - reserved_usd
            log.info("AI 요금 $%.4f, 오늘 $%.2f/$%.2f", actual_usd, self._spent, self._limit)
