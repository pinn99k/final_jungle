"""언제 할지 모르지만 하게 되면 급한 말을 미리 뽑는다. 소리를 만들어 두면 일이 생겼을 때 바로 말할 수 있다."""

from app.host.compat import Obj, copy
from app.host.core import Show
from app.host.events import FLINCH, OOPS

# 임시. 상품이 많은 방송에서 소리를 만드느라 다음 말이 밀리지 않게 막는다.
MOST = 60


def _twin(show: Show) -> Show:
    """방송을 건드리지 않고 미리 해 볼 사본. 재료는 바뀌지 않으므로 함께 쓴다."""
    twin = object.__new__(Show)
    twin.__dict__.update(show.__dict__)
    twin.s = copy(show.s)
    return twin


def _said(show: Show, event: Obj, now: float, breaking: bool) -> list[str]:
    """말하고 있던 상품의 일이면(breaking) 하던 말을 끊고 알리느라 여는 말이 빠진다."""
    twin = _twin(show)
    twin.talking = lambda: {event.product: None} if breaking else {}  # type: ignore[method-assign]
    twin.s.flash = []
    twin.s.now = now
    twin.push(Obj(event, t=now))
    coming = twin.pending(now)
    return list(coming.texts) if coming else []


def on_air(show: Show) -> str | None:
    return show.s.shown.name if show.s.shown else show.s.product


def foresee(show: Show, now: float) -> list[str]:
    """지금 상품과 사이즈마다 다 팔리거나 얼마 안 남으면 할 말. 지금 보여 주는 상품의 것이 앞에 온다.

    같은 일도 차례마다 다른 문장으로 말하므로, 하나를 말하고 나면 다시 부른다.
    """
    texts: list[str] = []
    calls = [*OOPS, *(line for lines in FLINCH.__dict__.values() for line in lines)]
    s = show.s
    keys = sorted(
        (key for key, left in s.stock.__dict__.items() if left),
        key=lambda key: not key.startswith(f"{on_air(show)}|"),
    )
    for key in keys:
        name, _, size = key.rpartition("|")
        alone = sum(other.startswith(f"{name}|") for other in s.stock.__dict__) == 1
        event = Obj(type="stock", product=name, size=None if alone else size)
        shown = name == on_air(show)
        if not shown:
            texts += calls
        texts += _said(show, Obj(event, left=0), now, True)
        if (
            not shown
        ):  # 다른 상품도 방금 이름을 댔으면 끊고 알린다. 다 팔린 말만 두 가지로 만들어 둔다.
            texts += _said(show, Obj(event, left=0), now, False)
        few = max(1, int((s.base[key] or 0) * 0.1))
        if few < s.stock[key]:
            texts += _said(show, Obj(event, left=few), now, shown)
    return list(dict.fromkeys([*texts, *calls]))[:MOST]
