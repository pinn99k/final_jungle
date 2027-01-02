"""돈이 나가는 AI 호출의 하루 상한. 적어 둘 파일을 주지 않으면 서버를 다시 켤 때 처음부터 센다."""

import json
import logging
import math
from collections.abc import Callable
from datetime import UTC, date, datetime, timedelta
from pathlib import Path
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

    def __init__(
        self,
        limit_usd: float,
        today: Callable[[], date] = korean_day,
        file: Path | None = None,
    ) -> None:
        self._limit = limit_usd
        self._today = today
        self._day = today()
        self._file = file
        self._held = 0.0  # 쓴 돈 가운데 실제 값을 아직 모르는 것
        self._spent = self._read()
        self._lock = Lock()

    def _read(self) -> float:
        """껐다 켜도 이어서 센다. 적힌 것을 읽지 못하면 다 쓴 것으로 친다."""
        if self._file is None or not self._file.exists():
            return 0.0
        try:
            written = json.loads(self._file.read_text())
            spent = float(written["usd"])
            if written["day"] != self._day.isoformat():
                return 0.0
            self._held = float(written.get("held", 0))
            return spent
        except (OSError, ValueError, KeyError, TypeError) as error:
            log.error("쓴 돈을 읽지 못해 오늘은 부르지 않음: %s", type(error).__name__)
            return math.inf

    def _write(self) -> None:
        if self._file is None:
            return
        # 쓰다가 꺼져도 앞에 적은 것이 남게 다른 이름으로 쓰고 바꾼다.
        half = self._file.with_suffix(".half")
        half.write_text(
            json.dumps({"day": self._day.isoformat(), "usd": self._spent, "held": self._held})
        )
        half.replace(self._file)

    def _turn_day(self) -> date:
        day = self._today()
        if day != self._day:
            self._day, self._spent, self._held = day, 0.0, 0.0
        return day

    def used(self) -> float:
        """오늘 쓴 돈. 답을 기다리거나 끊긴 부름은 가장 비싸게 잡은 값으로 든다."""
        with self._lock:
            self._turn_day()
            return self._spent

    def reserve(self, most_usd: float) -> date:
        """상한을 넘으면 OverBudget. 돌려준 날짜는 settle에 그대로 넘긴다."""
        with self._lock:
            day = self._turn_day()
            if self._spent + most_usd > self._limit:
                raise OverBudget(f"오늘 ${self._spent:.2f}, 상한 ${self._limit:.2f}")
            self._spent += most_usd
            self._held += most_usd
            try:
                self._write()
            except OSError as error:
                self._spent -= most_usd
                self._held -= most_usd
                raise OverBudget(f"쓴 돈을 적지 못함: {type(error).__name__}") from error
            return day

    def settle(self, day: date, reserved_usd: float, actual_usd: float) -> None:
        with self._lock:
            # 자정을 넘겨 끝난 호출은 이미 새로 센 날과 상관없다.
            if day == self._day:
                self._spent += actual_usd - reserved_usd
                self._held = max(0.0, self._held - reserved_usd)
                try:
                    self._write()
                except OSError:  # 부르기 전에 넉넉히 적어 두었으니 모자라게 세지 않는다
                    log.warning("쓴 돈을 적지 못함")
            # 둘을 더한 것만 적으면, 겹쳐 부른 것이 끝날 때마다 줄어들어 잘못 센 것처럼 보인다.
            log.info(
                "AI 요금 $%.4f, 오늘 확인한 요금 $%.4f"
                " + 기다리거나 끊긴 부름을 가장 비싸게 잡은 값 $%.4f = $%.2f/$%.2f",
                actual_usd,
                self._spent - self._held,
                self._held,
                self._spent,
                self._limit,
            )
