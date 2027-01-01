"""AI가 보낸 답을 읽는다. 모양이 틀린 칸은 버려서, 뒤의 판단이 이상한 값에 걸려 멈추지 않게 한다."""

import json
import re
from typing import Any

from app.host.compat import Obj, text

# 짝을 잃은 반쪽 글자. 그대로 두면 나중에 보내거나 저장할 때 터진다.
_BROKEN = re.compile("[\ud800-\udfff]")


def parse(raw: str) -> dict | None:
    """답 앞뒤에 붙은 말은 떼고 { }만 읽는다."""
    try:
        found = json.loads(raw[raw.index("{") : raw.rindex("}") + 1])
    except (ValueError, RecursionError):
        return None
    return found if isinstance(found, dict) else None


def _said(raw: str) -> list[str]:
    """끝까지 오지 않은 답에서 다 적힌 문장만 꺼낸다. 길어지다 잘린 답은 같은 말을 되풀이하기도 해서 앞의 몇 개만 쓴다."""
    found = re.search(r'"say"\s*:\s*\[', raw)
    if not found:
        return []
    said = []
    for one in re.finditer(r'\s*("(?:[^"\\]|\\.)*")\s*(?:,|(\]))?', raw[found.end() :]):
        if one.start() != (said[-1][1] if said else 0):
            break
        try:
            said.append((json.loads(one[1], strict=False), one.end()))
        except ValueError:
            break
        if one[2]:
            break
    return list(dict.fromkeys(text for text, _ in said))[:5]


def _word(x: Any) -> str | None:
    if isinstance(x, bool) or not isinstance(x, str | int | float):
        return None
    return _BROKEN.sub("", text(x))


def _words(x: Any) -> list[str]:
    xs = x if isinstance(x, list) else [x]
    return [w for w in map(_word, xs) if w is not None]


def _rows(x: Any) -> list[dict]:
    return [r for r in x if isinstance(r, dict)] if isinstance(x, list) else []


def _pick(row: dict, *names: str) -> dict[str, str | None]:
    return {n: _word(row.get(n)) for n in names}


def read_host(raw: str) -> Obj | None:
    """솔이의 답. cut이면 끝까지 오지 않아 다 적힌 문장만 남긴 것이다."""
    x = parse(raw)
    if x is None:
        return Obj(say=_words(_said(raw)), did=[], cut=True) if "{" in raw else None
    owner = x.get("owner")
    return Obj(
        _pick(x, "block", "pick", "show", "face", "recommend"),
        say=_words(x.get("say")),
        did=_words(x.get("did")),
        owner=Obj(_pick(owner, "kind", "push", "stop")) if isinstance(owner, dict) else None,
    )


def read_bot(raw: str) -> Obj | None:
    """관리봇의 답."""
    x = parse(raw)
    if x is None:
        return None
    return Obj(
        chats=[
            Obj(_pick(r, "id", "topic", "hide", "say", "reply"), danger=r.get("danger") is True)
            for r in _rows(x.get("chats"))
        ],
        topics=[
            Obj(
                _pick(r, "id", "label", "kind", "word", "answer"),
                known=r.get("known") if isinstance(r.get("known"), bool) else None,
            )
            for r in _rows(x.get("topics"))
        ],
        notes=[Obj(_pick(r, "name", "note")) for r in _rows(x.get("notes"))],
    )
