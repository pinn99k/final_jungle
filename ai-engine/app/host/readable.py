"""자막은 그대로 두고, 소리로 읽을 때만 숫자와 단위와 영어 글자를 풀어 쓴다."""

import re

_DIGIT = ["", "일", "이", "삼", "사", "오", "육", "칠", "팔", "구"]
_HOUR = "_ 한 두 세 네 다섯 여섯 일곱 여덟 아홉 열 열한 열두".split()
_HOUR[0] = ""
_TEN = ["", "열", "스물", "서른", "마흔", "쉰", "예순", "일흔", "여든", "아흔"]
_UNIT = {
    "cm": "센티미터",
    "mm": "밀리미터",
    "kg": "킬로그램",
    "g": "그램",
    "L": "리터",
    "%": "퍼센트",
}
_LETTER = dict(
    pair.split(":")
    for pair in (
        "A:에이 B:비 C:씨 D:디 E:이 F:에프 G:지 H:에이치 I:아이 J:제이 K:케이 L:엘 M:엠 "
        "N:엔 O:오 P:피 Q:큐 R:알 S:에스 T:티 U:유 V:브이 W:더블유 X:엑스 Y:와이 Z:제트"
    ).split()
)

_PHONE = re.compile(r"\d{2,4}-\d{3,4}-\d{4}", re.ASCII)
_OCLOCK = re.compile(r"(\d{1,2})시(?!간)", re.ASCII)
_COUNTED = re.compile(
    r"(?<![\d,.])([1-9]\d?)(시간|개(?!월)|명|벌|장|번|가지|켤레|마리|분께|살)", re.ASCII
)
_NUMBER = re.compile(r"(\d[\d,]*)(\.\d+)?\s?(cm|mm|kg|g|L|%)?(?![A-Za-z])", re.ASCII)
_PAUSE = re.compile(r"(?:,|[가-힣](?:고|서|면|데|니까|라|며|지만|도록)) (?=\S)")


def _own(n: int) -> str:
    """개수를 세는 우리말: 21 → 스물한"""
    return "스무" if n == 20 else _TEN[n // 10] + _HOUR[n % 10]


def _four(n: int) -> str:
    said = ""
    for unit, size in [("천", 1000), ("백", 100), ("십", 10), ("", 1)]:
        digit = n // size % 10
        if digit:
            said += ("" if digit == 1 and unit else _DIGIT[digit]) + unit
    return said


def count(n: int) -> str:
    """129000 → 십이만 구천"""
    if not n:
        return "영"
    tens, low = divmod(n, 10000)
    many = "만" if tens == 1 else f"{_four(tens)}만" if tens else ""
    return " ".join(part for part in (many, _four(low)) if part)


def readable(text: str) -> str:
    def phone(m: re.Match) -> str:
        parts = m[0].split("-")
        return ", ".join("".join(_DIGIT[int(d)] or "공" for d in part) for part in parts)

    def oclock(m: re.Match) -> str:
        hour = int(m[1])
        return f"{_HOUR[hour]} 시" if 0 < hour < len(_HOUR) else m[0]

    def number(m: re.Match) -> str:
        whole, point, unit = m.groups()
        n = int(whole.replace(",", ""))
        if n > 99_999_999:
            return m[0]
        said = count(n)
        if point:
            said += " 점 " + "".join(_DIGIT[int(d)] or "영" for d in point[1:])
        if unit:
            said += f" {_UNIT[unit]}"
        return said + ("," if whole.endswith(",") else "")

    text = _PHONE.sub(phone, text)
    text = _OCLOCK.sub(oclock, text)
    text = _COUNTED.sub(lambda m: f"{_own(int(m[1]))} {m[2]}", text)
    text = _NUMBER.sub(number, text)
    text = text.replace("XXL", "투엑스라지").replace("XL", "엑스라지")
    return re.sub("[A-Z]", lambda m: _LETTER[m[0]], text)


def halves(text: str) -> list[str]:
    """긴 문장을 숨 쉴 만한 곳에서 둘로 나눈다. 앞쪽을 말하는 동안 뒤쪽을 만들어 첫소리를 당긴다."""
    if len(text) < 26:
        return [text]
    places = [m.end() for m in _PAUSE.finditer(text) if m.end() > 8 and len(text) - m.end() > 8]
    if not places:
        return [text]
    middle = min(places, key=lambda i: abs(i - len(text) / 2))
    return [text[:middle].strip(), text[middle:]]
