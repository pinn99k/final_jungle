"""엔진이 쓰는 작은 도구 모음.

엔진은 브라우저에서 먼저 만들고 핑구 님이 들어 보며 다듬은 것을 옮겼다. 두 언어가 다르게 셈하는 곳
(없는 칸, 반올림, 정규식, 숫자를 글로 적기)을 여기 한곳에서 맞춘다. 여기를 고치면 솔이의 말이 달라질 수 있다.
"""

import math
import re
from collections.abc import Callable, Iterable
from datetime import datetime, timedelta
from decimal import ROUND_HALF_UP, Decimal
from functools import lru_cache
from typing import Any


class Obj:
    """이름으로 칸을 여는 상자. 없는 칸은 None이다. 같은 상자일 때만 같다고 본다."""

    def __init__(self, *parts: "Obj | dict | None", **more: Any) -> None:
        for part in parts:
            if part is not None:
                self.__dict__.update(part.__dict__ if isinstance(part, Obj) else part)
        self.__dict__.update(more)

    def __getattr__(self, name: str) -> Any:
        # 파이썬이 안에서 찾는 이름까지 None으로 답하면 복사와 디버거가 깨진다.
        if name.startswith("__"):
            raise AttributeError(name)
        return None

    def __getitem__(self, key: Any) -> Any:
        return self.__dict__.get(_name(key))

    def __setitem__(self, key: Any, value: Any) -> None:
        self.__dict__[_name(key)] = value

    def __contains__(self, key: Any) -> bool:
        return _name(key) in self.__dict__

    def __repr__(self) -> str:
        return f"Obj({', '.join(f'{k}={v!r}' for k, v in self.__dict__.items())})"


def _name(key: Any) -> str:
    return key if isinstance(key, str) else text(key)


def _order(box: Obj) -> list[str]:
    # 숫자로 된 이름은 작은 것부터 앞에 오고, 나머지는 넣은 차례다.
    names = list(box.__dict__)
    if not any(n.isdecimal() for n in names):
        return names
    digits = sorted((n for n in names if _is_index(n)), key=int)
    return digits + [n for n in names if not _is_index(n)]


def _is_index(name: str) -> bool:
    return name.isascii() and name.isdecimal() and (name == "0" or name[0] != "0")


def keys(box: Any) -> list:
    return [str(i) for i in range(len(box))] if isinstance(box, list) else _order(box)


def values(box: Any) -> list:
    return list(box) if isinstance(box, list) else [box.__dict__[k] for k in _order(box)]


def entries(box: Any) -> list:
    if isinstance(box, list):
        return [[str(i), x] for i, x in enumerate(box)]
    return [[k, box.__dict__[k]] for k in _order(box)]


def assign(box: Obj, *more: Obj | None) -> Obj:
    for part in more:
        if part is not None:
            box.__dict__.update(part.__dict__)
    return box


def get(box: Any, name: str) -> Any:
    return None if box is None else getattr(box, name, None)


def put(box: Any, name: Any, value: Any) -> Any:
    box[name] = value
    return value


def ensure(box: Any, name: Any, value: Any) -> Any:
    if box[name] is None:
        box[name] = value
    return box[name]


def bump(box: Any, name: str, by: int = 1) -> int:
    box[name] = box[name] + by
    return box[name]


def drop(box: Obj, name: Any) -> None:
    box.__dict__.pop(_name(name), None)


def copy(x: Any) -> Any:
    if isinstance(x, Obj):
        return Obj({k: copy(v) for k, v in x.__dict__.items()})
    if isinstance(x, list | tuple):
        return [copy(v) for v in x]
    if isinstance(x, dict):
        return dict(x)
    return x


def box(x: Any) -> Any:
    """JSON에서 읽은 값을 이름으로 여는 상자로 바꾼다."""
    if isinstance(x, dict):
        return Obj({k: box(v) for k, v in x.items()})
    return [box(v) for v in x] if isinstance(x, list) else x


def maybe(x: Any, then: Callable[[Any], Any]) -> Any:
    return None if x is None else then(x)


def either(x: Any, other: Any) -> Any:
    return other if x is None else x


def orelse(x: Any, other: Callable[[], Any]) -> Any:
    return other() if x is None else x


def truthy(x: Any) -> bool:
    """빈 목록도 있는 것으로 친다. 없음, 0, 빈 글, False만 거짓이다."""
    return x is not None and (isinstance(x, list | tuple | dict | Obj) or bool(x))


def is_list(x: Any) -> bool:
    return isinstance(x, list | tuple)


def at(xs: Any, i: Any) -> Any:
    if xs is None:
        raise TypeError("없는 목록을 열었다")
    if isinstance(xs, Obj):
        return xs[i]
    if not isinstance(i, int):
        i = int(i)
    return xs[i] if -len(xs) <= i < len(xs) else None


def nth(xs: Any, i: Any) -> Any:
    """at()과 같되 앞에서만 센다. 0보다 작은 자리에는 아무것도 없다."""
    return None if not isinstance(xs, Obj) and int(i) < 0 else at(xs, i)


def shift(xs: list) -> Any:
    return xs.pop(0) if xs else None


def pop_last(xs: list) -> Any:
    return xs.pop() if xs else None


def splice(xs: list, start: int, count: int | float | None = None, *new: Any) -> list:
    start = max(0, len(xs) + start) if start < 0 else min(start, len(xs))
    end = len(xs) if count is None or count == math.inf else start + max(0, count)
    gone = xs[start:end]
    xs[start:end] = new
    return gone


def flat(xs: list) -> list:
    return [y for x in xs for y in (x if is_list(x) else [x])]


def unique(xs: Iterable) -> list:
    return list(dict.fromkeys(xs))


def total(xs: Iterable) -> int | float:
    # sum()은 소수를 더할 때 오차를 따로 모아 고쳐서 하나씩 더한 값과 끝자리가 달라진다.
    n = 0
    for x in xs:
        n += x
    return n


def most(*xs: Any) -> int | float:
    return max(xs, default=-math.inf)


def least(*xs: Any) -> int | float:
    return min(xs, default=math.inf)


def compare(a: Any, how: str, b: Any) -> bool:
    """없는 값과는 어느 쪽도 크거나 작지 않다."""
    if a is None or b is None:
        return False
    if how == ">":
        return a > b
    if how == "<":
        return a < b
    return a >= b if how == ">=" else a <= b


def collate(a: str, b: str) -> int:
    return (a > b) - (a < b)


def number(x: Any) -> int | float:
    if x is None:
        return math.nan
    if isinstance(x, bool):
        return int(x)
    if isinstance(x, int | float):
        return x
    x = x.strip()
    if not x:
        return 0
    if not re.fullmatch(r"[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?", x, re.ASCII):
        return math.nan
    return int(x) if re.fullmatch(r"[+-]?\d+", x, re.ASCII) else float(x)


def round_half(x: float) -> int:
    return math.floor(x + 0.5) if math.isfinite(x) else x


def fixed(x: float, digits: int) -> str:
    """반올림한 글. 소수를 있는 그대로 펼쳐 놓고 반올림해야 끝자리가 맞는다."""
    return f"{Decimal(x).quantize(Decimal(1).scaleb(-digits), ROUND_HALF_UP):f}"


def to(x: float, digits: int) -> int | float:
    return number(fixed(x, digits))


def comma(x: float) -> str:
    whole, _, rest = fixed(x, 3).partition(".")
    rest = rest.rstrip("0")
    return f"{int(whole):,}" + (f".{rest}" if rest else "")


def text(x: Any) -> str:
    if isinstance(x, str):
        return x
    if x is None:
        return "undefined"
    if isinstance(x, bool):
        return "true" if x else "false"
    if isinstance(x, float):
        if x != x:
            return "NaN"
        return str(int(x)) if x.is_integer() and abs(x) < 1e21 else repr(x)
    if is_list(x):
        return ",".join("" if y is None else text(y) for y in x)
    return "[object Object]" if isinstance(x, Obj) else str(x)


def join(xs: Iterable, sep: str) -> str:
    return sep.join("" if x is None else text(x) for x in xs)


_ESCAPES = {'"': '\\"', "\\": "\\\\", "\b": "\\b", "\f": "\\f"}
_ESCAPES |= {"\n": "\\n", "\r": "\\r", "\t": "\\t"}


def dumps(x: Any) -> str:
    if x is None:
        return "null"
    if isinstance(x, str):
        body = "".join(_ESCAPES.get(c) or (f"\\u{ord(c):04x}" if c < " " else c) for c in x)
        return f'"{body}"'
    if is_list(x):
        return "[" + ",".join(dumps(y) for y in x) + "]"
    if isinstance(x, Obj):
        return (
            "{" + ",".join(f"{dumps(k)}:{dumps(v)}" for k, v in entries(x) if v is not None) + "}"
        )
    return text(x)


class Day:
    """한국 시각의 날짜. 넘치는 날과 초는 다음 날과 다음 분으로 넘긴다. month는 0부터 센다."""

    def __init__(
        self, year: int, month: int, day: int, hour: int = 0, minute: int = 0, second: int = 0
    ) -> None:
        first = datetime(year + month // 12, month % 12 + 1, 1)
        self.when = first + timedelta(days=day - 1, hours=hour, minutes=minute, seconds=second)

    def __sub__(self, other: "Day") -> float:
        return (self.when - other.when).total_seconds() * 1000

    def get_month(self) -> int:
        return self.when.month - 1

    def get_date(self) -> int:
        return self.when.day

    def get_day(self) -> int:
        return (self.when.weekday() + 1) % 7

    def get_hours(self) -> int:
        return self.when.hour

    def get_minutes(self) -> int:
        return self.when.minute


# 그림 글자. 표준 re에는 \p{Extended_Pictographic}이 없어 유니코드 표에서 옮겼다.
_PICTURES = (
    r"\u00a9\u00ae\u203c\u2049\u2122\u2139\u2194-\u2199\u21a9-\u21aa\u231a-\u231b\u2328\u23cf"
    r"\u23e9-\u23f3\u23f8-\u23fa\u24c2\u25aa-\u25ab\u25b6\u25c0\u25fb-\u25fe\u2600-\u2604\u260e"
    r"\u2611\u2614-\u2615\u2618\u261d\u2620\u2622-\u2623\u2626\u262a\u262e-\u262f\u2638-\u263a"
    r"\u2640\u2642\u2648-\u2653\u265f-\u2660\u2663\u2665-\u2666\u2668\u267b\u267e-\u267f"
    r"\u2692-\u2697\u2699\u269b-\u269c\u26a0-\u26a1\u26a7\u26aa-\u26ab\u26b0-\u26b1\u26bd-\u26be"
    r"\u26c4-\u26c5\u26c8\u26ce-\u26cf\u26d1\u26d3-\u26d4\u26e9-\u26ea\u26f0-\u26f5\u26f7-\u26fa"
    r"\u26fd\u2702\u2705\u2708-\u270d\u270f\u2712\u2714\u2716\u271d\u2721\u2728\u2733-\u2734"
    r"\u2744\u2747\u274c\u274e\u2753-\u2755\u2757\u2763-\u2764\u2795-\u2797\u27a1\u27b0\u27bf"
    r"\u2934-\u2935\u2b05-\u2b07\u2b1b-\u2b1c\u2b50\u2b55\u3030\u303d\u3297\u3299\U0001f004"
    r"\U0001f02c-\U0001f02f\U0001f094-\U0001f09f\U0001f0af-\U0001f0b0\U0001f0c0"
    r"\U0001f0cf-\U0001f0d0\U0001f0f6-\U0001f0ff\U0001f170-\U0001f171\U0001f17e-\U0001f17f"
    r"\U0001f18e\U0001f191-\U0001f19a\U0001f1ae-\U0001f1e5\U0001f201-\U0001f20f\U0001f21a"
    r"\U0001f22f\U0001f232-\U0001f23a\U0001f23c-\U0001f23f\U0001f249-\U0001f25f"
    r"\U0001f266-\U0001f321\U0001f324-\U0001f393\U0001f396-\U0001f397\U0001f399-\U0001f39b"
    r"\U0001f39e-\U0001f3f0\U0001f3f3-\U0001f3f5\U0001f3f7-\U0001f3fa\U0001f400-\U0001f4fd"
    r"\U0001f4ff-\U0001f53d\U0001f549-\U0001f54e\U0001f550-\U0001f567\U0001f56f-\U0001f570"
    r"\U0001f573-\U0001f57a\U0001f587\U0001f58a-\U0001f58d\U0001f590\U0001f595-\U0001f596"
    r"\U0001f5a4-\U0001f5a5\U0001f5a8\U0001f5b1-\U0001f5b2\U0001f5bc\U0001f5c2-\U0001f5c4"
    r"\U0001f5d1-\U0001f5d3\U0001f5dc-\U0001f5de\U0001f5e1\U0001f5e3\U0001f5e8\U0001f5ef"
    r"\U0001f5f3\U0001f5fa-\U0001f64f\U0001f680-\U0001f6c5\U0001f6cb-\U0001f6d2"
    r"\U0001f6d5-\U0001f6e5\U0001f6e9\U0001f6eb-\U0001f6f0\U0001f6f3-\U0001f6ff"
    r"\U0001f7da-\U0001f7ff\U0001f80c-\U0001f80f\U0001f848-\U0001f84f\U0001f85a-\U0001f85f"
    r"\U0001f888-\U0001f88f\U0001f8ae-\U0001f8af\U0001f8bc-\U0001f8bf\U0001f8c2-\U0001f8cf"
    r"\U0001f8d9-\U0001f8ff\U0001f90c-\U0001f93a\U0001f93c-\U0001f945\U0001f947-\U0001f9ff"
    r"\U0001fa58-\U0001fa5f\U0001fa6e-\U0001faff\U0001fc00-\U0001fffd"
)


class Pattern:
    """브라우저의 정규식처럼 찾는다. \\d, \\w, \\b는 영어와 숫자만, $는 글의 맨 끝만 가리킨다."""

    def __init__(self, source: str, flags: str = "") -> None:
        self.source, self.flags, self.all = source, flags, "g" in flags
        how = re.ASCII | (re.IGNORECASE if "i" in flags else 0)
        how |= re.MULTILINE if "m" in flags else 0
        self.re = re.compile(_translate(source, "m" in flags), how)

    def test(self, x: Any) -> bool:
        return self.re.search(text(x)) is not None


_SPACES = r"\t\n\x0b\x0c\r \xa0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000\ufeff"


def _translate(source: str, lines: bool) -> str:
    out, i, inside = [], 0, False
    while i < len(source):
        c = source[i]
        if c == "\\":
            pair = source[i : i + 2]
            if source.startswith(r"\p{Extended_Pictographic}", i):
                out.append(_PICTURES if inside else f"[{_PICTURES}]")
                i += len(r"\p{Extended_Pictographic}")
                continue
            wide = re.match(r"\\u\{([0-9A-Fa-f]+)\}", source[i:])
            if wide:
                out.append(f"\\U{int(wide[1], 16):08x}")
                i += wide.end()
                continue
            # re.ASCII를 켜면 \s가 전각 빈칸을 놓치므로 펼쳐 적는다.
            if pair == r"\s":
                out.append(_SPACES if inside else f"[{_SPACES}]")
            elif pair == r"\S":
                out.append(f"[^{_SPACES}]")
            else:
                out.append(pair[1] if pair[1] in "/" else pair)
            i += 2
            continue
        if inside:
            inside = c != "]"
            out.append("\\[" if c == "[" else c)
        elif source.startswith("[^]", i):
            out.append(r"(?:.|[\n\r\u2028\u2029])")
            i += 3
            continue
        elif c == "[":
            inside = True
            out.append(c)
            if source[i + 1 : i + 2] == "^":
                out.append("^")
                i += 1
        elif c == "$" and not lines:
            out.append(r"\Z")
        else:
            out.append(c)
        i += 1
    return "".join(out)


@lru_cache(maxsize=4096)
def rx(source: str, flags: str = "") -> Pattern:
    return Pattern(source, flags)


def match(x: str, how: Pattern) -> list | None:
    """g가 붙은 것은 찾은 글을 모두, 아니면 처음 찾은 것과 그 안의 묶음을 준다. 없으면 None."""
    if how.all:
        return [m.group() for m in how.re.finditer(x)] or None
    m = how.re.search(x)
    return None if m is None else [m.group(), *m.groups()]


def match_all(x: str, how: Pattern) -> list[list]:
    return [[m.group(), *m.groups()] for m in how.re.finditer(x)]


def sub(x: str, how: Pattern | str, to: str | Callable[..., Any]) -> str:
    if isinstance(how, str):
        return x.replace(how, to if isinstance(to, str) else text(to(how)), 1)

    def swap(m: re.Match) -> str:
        if not isinstance(to, str):
            return text(to(*[m.group(), *m.groups()][: _arity(to)]))
        return re.sub(r"\$(\d|&)", lambda d: m.group(0 if d[1] == "&" else int(d[1])) or "", to)

    return how.re.sub(swap, x, count=0 if how.all else 1)


def _arity(f: Callable) -> int | None:
    code = getattr(f, "__code__", None)
    return None if code is None or code.co_flags & 4 else code.co_argcount


def split(x: str, how: Pattern | str) -> list[str]:
    if isinstance(how, str):
        return x.split(how) if how else list(x)
    out, start = [], 0
    if not x:
        return [] if how.re.fullmatch("") else [""]
    for m in how.re.finditer(x):
        if m.end() == m.start() and m.start() in (start, len(x)):
            continue
        if m.start() >= len(x):
            break
        out += [x[start : m.start()], *m.groups()]
        start = m.end()
    return [*out, x[start:]]
