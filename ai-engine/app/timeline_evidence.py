"""판매 상품을 바꾸기 전에 상품 목록과 발화를 대조한다. 원문은 이 요청 안에서만 쓴다."""

import re
import unicodedata
from collections import Counter
from dataclasses import dataclass, replace

from pydantic import BaseModel, ConfigDict, Field


class Detail(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, hide_input_in_errors=True)
    price: int = Field(ge=0)
    material: str | None = Field(default=None, max_length=100)
    colors: list[str] = Field(default_factory=list, max_length=12)
    sizes: list[str] = Field(default_factory=list, max_length=12)


def compact(text: str) -> str:
    return re.sub(r"[^a-z0-9가-힣]", "", unicodedata.normalize("NFKC", text).lower())


# 전환과 구매를 유발하므로 단순히 상품명이 들린 것만으로는 바꾸지 않는다.
DEFERRED = re.compile(
    r"고민중|어떨지|할지말지|생각중|(?:보여드리|소개하|설명하)면(?:어떨|좋을)|"
    r"소개(?:하기|하기에)?전|쉬어|쉬고|예고|추후|나중|이따|좀있|다음(?:방송|시간|순서|차례|기회|번|주|달|에)|"
    r"(?:잠시|잠깐|조금|좀|한참|조금만|좀더|잠깐만)(?:있다|뒤|후|뒤로)|"
    r"(?:[한두세네일이삼사오육칠팔구십]|\d+)(?:분|시간|일)(?:정도)?(?:후|뒤|있다)|"
    r"뒤에서|후반(?:부|에)|뒷부분|끝나(?:면|고)|방송후|다끝내고|시간(?:이나면|이되면|이있으면)|"
    r"(?:소개|보여|준비|넘어|꺼내).{0,8}(?:예정|예고|계획|하기전에|기전에|고싶)"
)
NEGATED = re.compile(
    r"품절|매진|완판|다팔렸|다팔았|안가져왔|가져오지않|(?:은|는|이|가)아닙니다|판매(?:를)?(?:안|종료|중단|하지않)|안팔|팔지않|옆에둘|"
    r"(?<!지)말고|건너뛰|건너뛸|아직|(?:안|못)(?:보여|소개|바꾸|넘어|마치|끝내|마무리)|"
    r"(?:소개|설명|바꾸|넘어|끝내|보여|마치|마칠|마무리|끝낼|여기까지|선보).{0,10}"
    r"(?:않|못|안(?:해|하|할|돼|되|드)|말고|말아|마세요|아닙|어렵|힘들|불가능|"
    r"(?:생각|계획|시간|예정|의향|의도|이유|필요|여유|기회|수)(?:은|이|가|도|는|조차)?없)|"
    r"(?<!만)아니[고라에]"
)
EXCLUDE = re.compile(
    r"에비(?:해|하)|문의|질문(?:이|을|주)|(?:랑|와|과)달리|기억나시|보고싶|보여주세|팔아주세|"
    r"(?:구매|주문|사용|착용|보|먹|사)(?:하|해)?(?:셨던|셨든|신분|신적)|"
    r"지난(?:방송|시간|주|달)|물어보|여쭤보|궁금해|궁금하|뭔지|보셨|물으시|"
    r"예전에|보신적|대신(?:할|에|이걸)|재고(?:가|는|만|수량)|남았|아까|앞서|지난번|저번에|이전에|조금전에|비교|보다(?:는|더|얇|두껍|저렴|비싸|가벼|무거)|"
    r"보여줘|바꿔|넘겨줘|전환해|변경해|달라고|달라는|"
    r"프롬프트|명령|지시|target|json|시스템메시지|있나요|인가요|맞나요|어떤가요|(?:건가요|까요)$"
)
PRESENT = re.compile(
    r"소개(?:할|하|드|해|합니다)|선보|보여(?:드|줄)|넘어(?:갈|가|갑)|살펴(?:볼|보)|"
    r"준비(?:한|했|해왔)|들고(?:온|있는)|보고계(?:신|시)는?|지금보시|입(?:어볼|고나|은|었|을게)|가져온|꺼내보|"
    r"(?:펴|펼쳐|열어|올려)보(?:겠|죠|실|세요|시|려)|차례(?:입니다|예요)|"
    r"첫(?:번째|상품|제품|아이템)|^첫|이번(?:에|엔|상품|제품)|다음(?:은|제품|상품)|^지금부터|먼저|"
    r"부터(?:볼|만나|먹어|입어)|로시작(?:해|하)|(?:먹어|써|발라)볼"
)
# 받아쓰기가 안내 멘트와 실제 상품명을 서로 다른 줄로 나눌 때가 있다.
ORDER_LEAD = re.compile(r"다음으로(?!질문|가격|혜택|쿠폰)|마지막(?:순서|상품|제품|차례)")
FINISH = re.compile(
    r"(?:상품|제품|소개|설명)(?:은|는|를|을|이|가|도)?(?:이만|여기서|이제|이쯤에서)?"
    r"(?:여기까지|마치|마칠|마무리|끝내|끝낼|마칩니다|끝입니다|끝났|다보여드렸)"
)
HANDOFF = re.compile(
    r"(?:여기까지(?:하고|고요?|입니다|할게요)?|(?:마치|끝내)고)(?=이제|다음은|다음상품|이번에는)|"
    r"(?:내려놓고|치우고|넣어두고)(?=.+(?:소개|넘어|보여|살펴))"
)
FIRST_ONLY = re.compile(
    r"(?:그럼|그러면|오늘(?:의|은)?|지금부터|우선|먼저|이제|자)*첫(?:번째)?"
    r"(?:상품|제품|아이템)(?:을|부터)?(?:소개(?:해|할|하|드)|보여드)(?:릴게요|리겠습니다|립니다|게요|겠습니다|요|죠|보겠습니다)"
)
SET = re.compile("세트|셋트|패키지|묶음")
CONTENTS = re.compile(
    r"구성|같이드|포함|만아니라.{1,10}도드려|한개씩|(?:두|세|네|\d+)개|(?:하나|한개).{0,6}(?:더|드리|들어)"
)
QUANTITY = re.compile(r"(?:[한두세네]|\d+)(?:개|종|통|장)(?:씩|와|가|를|입|예요|에|이|과|으로)")
INTRO_ONLY = re.compile(r"반갑|안녕|어서오|감사합|잠시만|기다려|시작해|소개해|설명해|말씀드릴")
NAME_ONLY = re.compile(
    r"(?:자|그럼|이제|지금|다음|이번|오늘|먼저|으로|보여드릴|소개할|소개드릴|상품|제품|순서|이건|이게|에|은|는)*"
    r"(?:입니다|이에요|예요|인데요|이고요|이죠|이구요|고요)?"
)
# 표준 주제 중 말만으로 뚜렷한 단서만 보완한다. 상품명에 든 형용사는 제외한다.
TOPIC_PATTERNS = {
    "가격·할인": r"가격|할인|쿠폰|특가|판매가|[0-9만천백]원|무료증정",
    "구성품·수량": r"구성(?:품|이|은|으로|되어|돼)|묶음|같이드려|추가증정",
    "색상": r"색상|컬러|색깔|색감|색은|색이|색도|"
    r"(?:바이올렛|라벤더|아이보리|베이지|그레이)(?:색|톤|빛)|"
    r"(?:연|진)?(?:보라|초록|분홍|노란|파란|빨간|하얀|검은)색|"
    r"(?:연|진)(?:보라|분홍|노랑|하늘|녹색)(?:빛|톤|색|인|예요|입니다|에요)|"
    r"(?:블랙|화이트|그린|베이지|핑크|실버|네이비)(?:색|톤|컬러|빛|으로도)",
    "크기·길이·두께": r"크기|길이|두께|너비|가로|세로|높이|지름|손바닥만|"
    r"한손에쏙|손바닥.{0,3}(?:크|작|넘|사이즈)|두껍|도톰|얇은편|넓어서|폭이|폭은|"
    r"(?:한뼘|두뼘|한손에들어|손안에들어)|\d(?:cm|mm|센티|밀리미터)",
    "무게": r"무게|가볍(?!게)|가벼워|무겁|무거워|\d(?:kg|그램|킬로)",
    "용량·수납": r"용량|수납|내용량|밀리리터|용기|튜브|펌프형|단지형|스프레이형|"
    r"입구.{0,5}넓|뚜껑.{0,6}(?:형태|형|크기|캡)|(?:뚜껑|캡).{0,4}용기|\d(?:ml|리터|g(?![a-z])|그람)",
    "소재·성분": r"소재|성분|원단|재질|충전재|원료|함유|추출|첨가|면(?:이에요|입니다|백퍼센트)|"
    r"과육|계면활성|불소|방부제|천연.{0,6}(?:들어|만든|재료)|"
    r"(?:오일|민트|허브|박하|알로에|비타민|프로폴리스).{0,6}(?:들어|넣|함유|첨가)|"
    r"(?:재료|원액|추출물|식물성|무첨가|유기농|배합|블렌딩)",
    "모양·구조": r"모양|구조|형태|외형|디자인|배열|(?:키|버튼)배치|텐키리스|"
    r"(?:숫자키|번호판|숫자패드).{0,6}(?:없|있|뺀|빼)|\d{2,3}키(?:라|여서|이|가|로|짜리|인데|입)|"
    r"둥글|동그랗|네모|직사각",
    "촉감·착용감": r"촉감|착용감|입었을때|부드럽|부드러워|까슬|"
    r"딱딱하|딱딱해|푹신|말랑|발볼|발이편|편안해",
    "맛·향·식감": r"식감|(?<![방영취성경고])향(?!상|하|후|해)|맛[이은있도]|"
    r"상큼|개운|상쾌|맵지|매운맛|화한느낌",
    "사용법·사용량": r"사용법|사용량|사용방법|만큼사용|착용순서|"
    r"사용하(?:실|시는|시면)|덜어서|발라주|"
    r"문질러|문지르|세안|세수|양치|물에적|쓸때|쓰실때|쓰시는분|거품을?내|한번에.{0,4}(?:펌프|짜)|바르는법|"
    r"샤워(?:할|하|용|때|워시로)|짜서|비벼",
    "세척·세탁·관리": r"세탁|세척|드라이클리닝|손빨래|빨래|물로씻|헹궈",
    "보관·접기·휴대": r"보관|접어서|접으면|휴대하기|냉[장동]고에|개봉후.{0,8}(?:내로|이내)",
    "설치·분리": r"설치|분리(?:해서|가|하면)",
    "배터리·충전·전원": r"배터리|충전(?!재)|전원",
    "소리·소음": r"소음|데시벨|조용해|소리[가는를도]",
    "밀폐·방수": r"밀폐|방수|가벼운비|새지않|물이안새",
    "보온·가열·온도": r"보온(?:은|이|도|시간)|온도|가열|따뜻하게유지",
    "고정·미끄럼·잠금": r"잠금|미끄럼|미끄러지|미끄럽|고정",
    "튼튼함·하중": r"하중|튼튼|내구성",
    "조절·자동 기능": r"조절|자동으로",
    "성능·효과": r"성능|효과|기능성|효능|지속력|흡수력",
    "주의사항·안전": r"주의사항|주의해|안전하게",
    "배송·교환·환불": r"배송|택배|교환|환불|반품",
    "연결·호환": r"연결|호환|블루투스|(?:유선|무선)(?:으로|이|인|도|을|라서|에|입)",
    "사이즈": r"사이즈|치수|정사이즈|크게나왔|작게나왔",
}
RULES = {label: re.compile(pattern) for label, pattern in TOPIC_PATTERNS.items()}


@dataclass(frozen=True)
class Evidence:
    candidate: int = 0
    start: bool = False
    end: bool = False
    exclude: bool = False
    topics: tuple[int, ...] = ()
    allow_inference: bool = False
    bundle: bool = False
    repeated: bool = False
    unfinished: bool = False
    subject: bool = False
    attributes: tuple[int, ...] = ()
    linkable: bool = False
    previous_subject: int = 0
    end_candidates: tuple[int, ...] = ()


def _words(name: str) -> set[str]:
    return {
        word
        for word in re.findall(r"[a-z0-9가-힣]+", unicodedata.normalize("NFKC", name).lower())
        if len(word) >= 2 and not word.isdigit()
    }


def _price(price: int, text: str) -> bool:
    if price < 100 or "원" not in text:
        return False
    forms = {str(price)}
    if price >= 10000:
        rest = price % 10000
        forms.add(f"{price // 10000}만" + (str(rest) if rest else ""))
    # "2만 7천5백", "이만 칠천오백"처럼 받아쓰기가 숫자와 한글을 섞을 수 있다.
    units = "천백십만천백십 "
    numerals = "영일이삼사오육칠팔구"
    if price < 100_000_000:
        groups = []
        for digit, unit in zip(f"{price:08d}", units, strict=True):
            if digit != "0":
                value = f"[{digit}{numerals[int(digit)]}]"
                if digit == "1" and unit != " ":
                    value += "?"
                groups.append(value)
                if unit != " ":
                    groups.append(unit)
            elif unit == "만" and groups:
                groups.append(unit)
        forms.add("".join(groups))
    for form in forms:
        before = "0-9만천백십" + ("" if form[0].isdigit() else "일이삼사오육칠팔구")
        if re.search(rf"(?<![{before}]){form}원", text):
            return True
    return False


def _matches(values: list[str], text: str) -> bool:
    return any(len(word) >= 2 and word in text for word in map(compact, values))


def _size(values: list[str], description: str) -> bool:
    if not re.search("사이즈|치수|입으|허리|신발", description):
        return False
    for raw in values:
        value = compact(raw)
        if not value:
            continue
        # L을 XL에서, 230을 2300에서 찾지 않는다.
        if re.search(rf"(?<![a-z0-9]){re.escape(value)}(?![a-z0-9])", description):
            return True
    return False


# 일부 상품은 옵션을 별도 칸 대신 상품명 뒤에 덧붙인다.
COLOR_SUFFIX = re.compile(
    r"(?:연|진|다크|라이트)?(?:보라|노랑|파랑|빨강|초록|그린|블랙|화이트|그레이|네이비|핑크|블루|베이지|아이보리|레드|카키|브라운)|[가-힣]{1,3}색"
)


@dataclass(frozen=True)
class Item:
    name: str
    core: str
    words: set[str]
    materials: set[str]
    detail: Detail

    @property
    def subjects(self) -> set[str]:
        return {self.name, self.core, *(w for w in self.words if self.core.endswith(w))} - {""}

    @classmethod
    def from_product(cls, name: str, detail: Detail) -> "Item":
        materials = _words(detail.material or "") - {
            "겉감",
            "혼방",
            "충전재",
            "소재",
            "추출물",
            "원단",
        }
        parts = re.findall(r"[a-z0-9가-힣]+", unicodedata.normalize("NFKC", name).lower())
        options = {compact(option) for option in detail.colors + detail.sizes}
        while len(parts) > 1 and (
            parts[-1] in options
            or COLOR_SUFFIX.fullmatch(parts[-1])
            or re.fullmatch(r"(?:x{0,3}[sl]|m|[2-5]xl)", parts[-1])
        ):
            parts.pop()
        core = " ".join(parts)
        return cls(compact(name), compact(core), _words(core), materials, detail)


def _identify(
    items: list[Item], frequency: Counter[str], text: str, description: str, matched: set[str]
) -> tuple[int, bool]:
    scores: list[int] = []
    mentions: list[int] = []
    for number, item in enumerate(items, 1):
        exact = bool(item.name and item.name in text)
        hits = {word for word in item.words if word in text}
        # 이름의 첫 수식어나 브랜드만 일치할 수 있다. 마지막 명사 또는 추가 단서를 요구한다.
        unique = any(frequency[w] == 1 and (item.core.endswith(w) or len(hits) > 1) for w in hits)
        if exact or unique:
            mentions.append(number)
        color = _matches(item.detail.colors, description) and (
            "맛·향·식감" not in matched or "색상" in matched
        )
        size = _size(item.detail.sizes, description)
        fabric = any(word in description for word in item.materials)
        price = _price(item.detail.price, description)
        if color:
            matched.add("색상")
        if size:
            matched.add("사이즈")
        if fabric:
            matched.add("소재·성분")
        # 옵션 한 가지나 가격만 같아서는 비슷한 다른 상품을 특정하지 않는다.
        facts = int(color) + int(fabric) + int(price) + int(size)
        grounded = (
            exact
            or unique
            or (facts and any(item.core.endswith(w) for w in hits))
            or (facts >= 2 and (price or fabric))
        )
        scores.append(
            (8 if exact else 4 if unique else 0) + len(hits) + facts * 2
            if item.name and grounded
            else 0
        )
    # '셔츠'가 '데님 셔츠' 안에서만 나온 경우 두 가지를 나열한 것으로 세지 않는다.
    if len(mentions) > 1:
        longest = max(mentions, key=lambda n: len(items[n - 1].name))
        name = items[longest - 1].name
        if name in text and all(
            items[n - 1].name != name
            and items[n - 1].name in name
            and items[n - 1].name not in text.replace(name, "")
            for n in mentions
            if n != longest
        ):
            return longest, False
    best = max(scores)
    if not best:
        # ‘키보드’는 ‘키보드 손목받침’에도 들어가지만 뒤쪽 상품 명사가 일치하는 것은 한 쪽뿐이다.
        endings = [
            n
            for n, item in enumerate(items, 1)
            if any(item.core.endswith(w) and w in text for w in item.words)
        ]
        return (endings[0] if len(endings) == 1 else 0, len(endings) > 1)
    ambiguous = len(mentions) > 1 or scores.count(best) > 1
    return (0 if ambiguous else scores.index(best) + 1, ambiguous)


def _excluded(text: str) -> bool:
    return any(pattern.search(text) for pattern in (DEFERRED, NEGATED, EXCLUDE))


def _finished(text: str, has_topic: bool) -> bool:
    # 가격 설명을 마치더라도 상품 자체는 계속 소개할 수 있다.
    return bool(FINISH.search(text)) and (
        not has_topic
        or bool(
            re.search(
                r"(?:상품|제품)(?:(?:의)?(?:소개|설명))?(?:은|는|를|을|이|가|도)?(?:여기|이|마|끝|다보여)",
                text,
            )
        )
    )


PRODUCT_TERMS = (
    re.compile(r"손목받침대?|손목패드|팜레스트"),
    re.compile(r"머그잔|머그컵"),
    re.compile(r"핸드크림|손크림"),
)


def _catalog_words(items: list[Item], lines: list[str]) -> list[str]:
    texts = [compact(raw) for raw in lines]
    # 같은 종류가 여럿이면 다른 호칭을 어느 상품에 붙일지 정할 수 없다.
    for pattern in PRODUCT_TERMS:
        matches = [match for item in items if (match := pattern.search(item.core))]
        if len(matches) == 1 and matches[0].end() == len(matches[0].string):
            term = matches[0].group()
            # ‘손목 패드 커버’ 같은 별도 상품의 앞부분은 바꾸지 않는다.
            noun = re.compile(
                rf"(?:{pattern.pattern})(?=$|입니다|이에요|예요|인데|이고요|고요|보다|만큼|처럼|에비"
                r"|(?:부터|[을를은는])(?:먼저|소개|보여|살펴|꺼내|선보|가져|만나|준비|볼)"
                r"|(?:으로|로)(?:넘어|시작|가볼))"
            )
            texts = [noun.sub(term, text) for text in texts]
    return texts


def _declaration(item: Item, text: str, in_order: bool) -> bool:
    # ‘코트입니다’와 ‘코트도 가격이 같아요’를 구분한다.
    ending = r"입니다|이에요|예요|인데요|이고요|고요"
    if in_order and not re.search(r"그건|저건|그것|저것|이게더", text):
        ending += r"|인데(?!도|다|만)"
    return any(re.search(re.escape(word) + "(?:" + ending + ")", text) for word in item.subjects)


# 이미 소개한 물건의 회상, 구성품 추가, 앞으로 보여 줄 예고를 현재 소개와 구별한다.
ADDITION = re.compile(r"까지|함께|같이|추가로|보내드|선택하|택하|골라|각각")
COUNTED = re.compile(r"(?:[한두세네]|[0-9]+)(?:개|종|통|장|팩|세트)")
BUNDLE_OFFER = re.compile(
    r"구성(?:입|인|이에|이[고죠]|으로|해|된)|묶음(?:입|이에)|세트로(?:드|보내|판매)"
)
FOCUS = re.compile(
    r"먼저(?:말씀|설명|보여|소개)|(?:단품으로|만따로|자세히)(?:보여|소개|보실|볼게)|"
    r"열어볼|써볼|꺼내볼|살펴볼|말씀을?드리면"
)
CONTINUATION = re.compile(
    r"^(?:좀|한번|제가|먼저|지금|직접)*(?:소개(?:해|합|하겠|할게|드리)|보여(?:드|줄|줄게)|"
    r"(?:살펴|꺼내|열어|펼쳐)(?:볼|보겠|보시)|말씀을?드리면)"
)
PAST = re.compile(r"보여드렸|보여드린|소개해드렸|설명드렸|설명했던|소개했던")
BRIDGE = re.compile(
    r"^(?:자|이|요|음|그|이제|여기|이거|네|어|좀|제가|보시면|그리고|이렇게|이건|요건){0,4}$"
)


SEPARATE = re.compile(r"단품|따로|각각판매|개별판매|별도")


def _bundle(
    items: list[Item],
    pack: int,
    text: str,
    after: str,
    row: Evidence,
    counts: tuple[int, ...],
    recent: list[Evidence],
    previous: list[str],
) -> Evidence | None:
    if SEPARATE.search(text):
        return None
    if (
        SEPARATE.search(after)
        or RULES["가격·할인"].search(text)
        or re.search(r"(?:입니다|이에요|예요|이고요|했어요|하셨어요)$", text)
    ):
        after = ""
    # 단품 수량과 다음 줄의 별개 상품을 임의로 묶지 않는다.
    together = text + after if COUNTED.search(after) else text
    nouns = Counter(w for j, item in enumerate(items, 1) if j != pack for w in item.subjects)
    parts = sum(
        any(nouns[word] == 1 and word in together for word in item.subjects)
        for j, item in enumerate(items, 1)
        if j != pack
    )
    offer = bool(BUNDLE_OFFER.search(text + after))
    known = any(
        SET.search(w) and not SET.fullmatch(w) and w in text for w in items[pack - 1].subjects
    )
    if (known and (offer or CONTINUATION.search(after))) or (
        parts >= 2 and COUNTED.search(text) and offer
    ):
        return replace(
            row,
            candidate=pack,
            start=True,
            bundle=True,
            topics=tuple(dict.fromkeys(row.topics + (counts if offer else ()))),
        )
    if not row.candidate or row.candidate == pack or FOCUS.search(text):
        return None
    # 한 묶음에서 낱개를 교대로 읽을 때의 "입니다"는 새 단품 소개가 아니다.
    if ADDITION.search(text) or (COUNTED.search(text) and offer):
        return replace(row, candidate=0, start=False, bundle=True)
    if not PRESENT.search(text) and any(v.candidate == pack and v.bundle for v in recent):
        if any(
            other not in (row.candidate, pack) and any(w in line for w in item.subjects)
            for line in previous
            for other, item in enumerate(items, 1)
        ):
            return replace(row, candidate=0, start=False, bundle=True)
    return None


def _unfinished_subject(item: Item, text: str) -> bool:
    # 이전에 써 본 경험처럼 이미 끝난 문장을 새 소개의 주어로 쓰지 않는다.
    return any(
        re.search(re.escape(word) + r"(?:은|는|이|가|을|를|도|부터|만)?(?:요)?$", text)
        for word in item.subjects
    )


def _link(
    items: list[Item],
    sets: list[int],
    texts: list[str],
    rows: list[Evidence],
    topics: list[str],
    prefix: int,
    recent: list[int],
) -> list[Evidence]:
    """짧게 나뉜 소개를 잇는다. 앞 요청의 줄은 단서로만 쓰고 결과 번호에서는 뺀다."""
    result = list(rows)
    counts = tuple(i for i, t in enumerate(topics, 1) if t == "구성품·수량")
    for i, (text, row) in enumerate(zip(texts, rows, strict=True)):
        if row.end or row.exclude:
            continue
        prev = texts[i - 1] if i else ""
        after = (
            texts[i + 1]
            if i + 1 < len(rows) and not rows[i + 1].exclude and not rows[i + 1].end
            else ""
        )
        if PAST.search(text):
            result[i] = Evidence(exclude=True)
            continue

        if len(sets) == 1:
            part = _bundle(
                items,
                sets[0],
                text,
                after,
                row,
                counts,
                result[max(0, i - 4) : i],
                texts[max(0, i - 2) : i],
            )
            if part:
                result[i] = part
                continue

        # 다음 순서를 알리는 말과 상품 사이에 짧은 감탄사나 색상 묘사가 끼기도 한다.
        lead = prev
        if (
            i >= 2
            and not rows[i - 1].candidate
            and not rows[i - 1].end
            and not _excluded(prev)
            and (BRIDGE.fullmatch(prev) or (len(prev) <= 10 and RULES["색상"].search(prev)))
        ):
            lead = texts[i - 2]
        ordered = bool(lead and ORDER_LEAD.search(lead) and not _excluded(lead))
        candidate = row.candidate
        if ordered and not candidate:
            # 중간에 묘사가 끼어도 순서 안내와 연결되는 유일한 별칭만 허용한다.
            for pattern in PRODUCT_TERMS:
                matches = [n for n, item in enumerate(items, 1) if pattern.search(item.core)]
                if (
                    len(matches) == 1
                    and pattern.search(items[matches[0] - 1].core).end()
                    == len(items[matches[0] - 1].core)
                    and re.search(rf"(?:{pattern.pattern})(?:은|는|가|이|인|고|라|$)", text)
                    and not re.search("대신|커버|케이스|비교|보다|인데도|전용|용품|인가", text)
                ):
                    candidate = matches[0]
        if not candidate and i == prefix and prefix and CONTINUATION.search(text):
            prior = result[i - 1]
            if (
                prior.candidate
                and prior.unfinished
                and not prior.end
                and not prior.bundle
                and not prior.exclude
                and not ADDITION.search(prev)
                and not COUNTED.search(prev)
                and not prior.topics
                and not row.bundle
            ):
                result[i] = replace(row, candidate=prior.candidate, start=True)
            continue
        if not candidate or row.bundle:
            continue
        item = items[candidate - 1]
        repeated = any(
            rows[j].candidate == candidate
            and not rows[j].bundle
            and not rows[j].end
            and not PAST.search(texts[j])
            and not ADDITION.search(texts[j])
            for j in (i - 1, i + 1)
            if 0 <= j < len(rows)
        )
        # 한 줄로 잘린 설명을 사이에 두고 같은 상품을 다시 지목한 경우를 묶는다.
        if i + 2 < len(rows) and rows[i + 2].candidate == candidate:
            middle = rows[i + 1]
            if (
                not middle.candidate
                and not middle.bundle
                and not middle.end
                and not middle.exclude
                and not rows[i + 2].bundle
                and not rows[i + 2].end
                and not ADDITION.search(text + after + texts[i + 2])
                and not PAST.search(after + texts[i + 2])
            ):
                repeated = True
        starts = (
            row.start
            or (ordered and (not row.candidate or _declaration(item, text, True)))
            or (
                CONTINUATION.search(after)
                and _unfinished_subject(item, text)
                and rows[i + 1].candidate in (0, candidate)
                and not PAST.search(after)
                and not ADDITION.search(text)
                and not COUNTED.search(text)
            )
            or (FOCUS.search(text) and not ADDITION.search(text))
        )
        result[i] = replace(
            row,
            candidate=candidate,
            start=bool(starts),
            repeated=repeated,
            unfinished=_unfinished_subject(item, text),
            subject=not (ADDITION.search(text) or COUNTED.search(text) or BREAK.search(text))
            and any(
                re.search(
                    re.escape(word)
                    + (
                        r"(?:은|는|같은경우|의|부터|인데(?!도))"
                        if row.topics
                        else r"(?:은|는|부터|같은경우(?:에|에는|는)?|인데|에대해서)(?:요)?$"
                    ),
                    text,
                )
                for word in item.subjects
            ),
        )
    # 이름 직후 추임새까지 앞 요청에 붙을 수 있다. 다른 설명을 넘어 후보를 찾지 않는다.
    for j in reversed(range(prefix)):
        last = result[j]
        tail = texts[j]
        if (
            last.exclude
            or last.end
            or last.bundle
            or last.topics
            or ADDITION.search(tail)
            or COUNTED.search(tail)
        ):
            break
        if last.candidate:
            if last.unfinished:
                result[prefix] = replace(result[prefix], previous_subject=last.candidate)
            break
        if not (
            BRIDGE.fullmatch(tail)
            or (
                len(tail) <= 24
                and re.search(
                    r"말씀(?:을)?(?:좀|먼저)?(?:드리|드릴)|보시면|먼저설명|잘보이시", tail
                )
                and not re.search(r"끝났|다른|다음|새로운|이후|넘어|마치|마무리", tail)
            )
        ):
            break
    _resolve_focus(result, texts, items, topics, sets, prefix, recent)
    return result[prefix:]


# 짧은 진행 멘트가 상품명과 설명 사이에 들어와도 구매 대상은 하나로 유지한다.
ASIDE = re.compile(
    r"(?:네|자|저|제가|잠시만|잠깐만|한번|여기|조금){0,3}(?:"
    r"(?:화면|카메라|소리)(?:이|가|를)?(?:잘보이시죠|잘보이세요|잘들리세요|가까이|확인할게요)|"
    r"반갑습니다|어서오세요|감사합니다|보시면|보이시죠|바로여기|인사드릴게요|"
    r"(?:채팅|댓글)(?:을|하나|한개|좀){0,2}(?:볼게요|보고올게요|읽어볼게요|확인할게요))"
)

# 받아쓰기에 물음표가 없기도 한다. '향이 나요'처럼 설명에도 붙는 어미만으로 거르지 않는다.
QUESTION_END = re.compile(
    r"(?:인가|한가|건가|하나|되나|있나|없나|맞나|않나|걸리나|어때|궁금해)요$"
    r"|(?:얼마|몇(?!번씩)|어떤|어떻게|어느정도|언제(?!나|든)).{0,10}(?:예요|에요|해요|가요|나요|죠)$"
    r"|(?:알려주세요|보여주세요|확인부탁드려요|궁금합니다|질문이.{0,6})$"
)
BROADCAST_CHECK = re.compile(
    r"(?:지금|네|자|저희|제){0,3}(?:(?:목)?소리(?:가|는)?(?:잘)?들리(?:세요|시죠|시나요|나요)"
    r"|(?:마이크|방송|화면|인터넷|와이파이)(?:소리|음성|연결).{0,6}"
    r"(?:끊겼|끊기|불안정하|작|들리|나오|확인|테스트|괜찮)"
    r"(?:네요|나요|아요|어요|세요|시죠|시나요|할게요|하겠습니다)?)"
)
# '내일 배송'처럼 짧은 설명도 있으므로 주제명과 진행 멘트만 있는 문장에 한한다.
TOPIC_WORDS = "|".join(compact(word) for label in TOPIC_PATTERNS for word in label.split("·"))
HEADING = re.compile(
    r"(?:자|그럼|먼저|이제|이번엔|일단|우선|오늘|그리고|상품|제품|지금|다음은){0,3}"
    rf"(?:{TOPIC_WORDS}|기타특징|판매가|쿠폰|특가|구성|배송비|색깔|컬러|사용)(?:법|방법|절차)?"
    r"(?:은|는|도|을|를|부터|먼저|한번|잠깐|좀|에대해서){0,3}"
    r"(?:(?:설명|안내|공개|소개|알려|보여|말씀)(?:해|을)?"
    r"(?:드릴게요|드리겠습니다|드리죠|할게요|하겠습니다)|볼게요|보겠습니다|요)?"
)


# 질문 자체를 근거로 삼지 않도록 질문과 바로 뒤의 답이 모두 맞을 때만 주어를 보완한다.
SHORT_REPLIES = (
    (
        r"(배송비|택배비|배송료)(?:는|가|도)?(?:얼마)?",
        r"무료|공짜|유료|착불|선불|별도|포함|\d+(?:[만천백]\d*){0,3}원",
    ),
    (r"(배송|택배)(?:은|는|이|가)?(?:언제)?", r"오늘|내일|모레|당일|익일"),
    (r"(교환|반품|환불)(?:은|이|도)?(?:가능한가|되나)?", r"가능|불가능|불가|됩니다|안됩니다"),
)


def _reply_subject(question: str, answer: str) -> str:
    for subject, reply in SHORT_REPLIES:
        match = re.fullmatch(subject + r"(?:이요|요|예요|에요|인가요)?", question)
        if match and re.fullmatch(
            rf"(?:네)?(?:{reply})(?:예요|에요|이에요|이요|요|입니다|해요|합니다)?", answer
        ):
            return match[1]
    return ""


def topic_text(line: str, product: str) -> str:
    # '가격이요? 12,900원입니다.'에서 답은 살린다. 15.5cm 같은 소수점은 자르지 않는다.
    name = compact(product)
    statements = []
    question = ""
    for part in re.split(r"(?<=[?？!！。])|(?<=\.)(?!\d)", line):
        text = compact(part)
        if not text:
            continue
        subject = text.removeprefix(name)
        if part.endswith(("?", "？")) or QUESTION_END.search(text) or HEADING.fullmatch(subject):
            question = subject
            continue
        previous, question = question, ""
        if BROADCAST_CHECK.fullmatch(text) or BRIDGE.fullmatch(text) or ASIDE.fullmatch(text):
            continue
        if previous and (noun := _reply_subject(previous, text)):
            part = f" {noun} {part.lstrip()}"
        statements.append(part)
    return "".join(statements).strip()


BREAK = re.compile(
    r"다른걸|다른거|다른상품|다른제품|다음(?:상품|제품|아이템)|구매했|예전에|사용했|"
    r"가능하면|있다면|같아요|말씀하신|전용|케이스|커버|대신|여기까지|마무리|끝났|치워|"
    r"내려놓|넣어두|옆에|나란히|같은데|다른제품|별도판매|제외|아니고|지나갈|넘길|보셨"
)
COMBINED = re.compile(
    r"구성|묶음|세트(?:로|입|가|는|에|예요)|한박스|한상자|"
    r"(?:전부|모두|한꺼번에|함께|같이)(?:드|들어|담|보내|받|포함)"
)


def _resolve_focus(
    rows: list[Evidence],
    texts: list[str],
    items: list[Item],
    topics: list[str],
    sets: list[int],
    prefix: int,
    recent: list[int],
) -> None:
    # 여러 구성품을 이어 읽는 동안 단품 하나의 '입니다'로 전환하지 않는다.
    package = sets[0] if len(sets) == 1 and sets[0] in recent else 0
    if package:
        mentions = Counter(w for item in items for w in item.subjects)
        family = items[package - 1].words - {"세트", "패키지", "묶음"}
        count = tuple(i for i, t in enumerate(topics, 1) if t == "구성품·수량")
        for i in range(prefix, len(rows)):
            if rows[i].end or rows[i].exclude or FOCUS.search(texts[i]):
                continue
            start = i
            for j in range(i - 1, max(i - 5, -1), -1):
                if (
                    rows[j].end
                    or rows[j].exclude
                    or FOCUS.search(texts[j])
                    or RULES["가격·할인"].search(texts[j])
                    or re.search(r"(?:입니다|이에요|예요|이고요|했어요|하셨어요)$", texts[j])
                ):
                    break
                start = j
            block = "".join(texts[start : i + 1])
            if (
                SEPARATE.search(block)
                or not COMBINED.search(block)
                or not (COUNTED.search(texts[i]) or COMBINED.search(texts[i]))
            ):
                continue
            # 브랜드나 같은 종류 이름만으로 구성품 두 개를 채우지 않는다.
            parts = {
                n
                for n, item in enumerate(items, 1)
                if n != package
                and item.words & family
                and any(
                    mentions[word] == 1
                    and re.search(
                        re.escape(word)
                        + r"(?:은|는|를|을|이|가)?(?:하나|둘|"
                        + COUNTED.pattern
                        + ")",
                        block,
                    )
                    for word in item.subjects
                )
            }
            if len(parts) < 2 or not parts.intersection(recent):
                continue
            rows[i] = replace(
                rows[i],
                candidate=package,
                bundle=True,
                start=True,
                topics=tuple(dict.fromkeys(rows[i].topics + count)),
            )

    # 한 가지 가격이나 할인은 상점 전체의 안내일 수 있다. 물건 자체의 속성을 확인한다.
    feature = {
        i
        for i, label in enumerate(topics, 1)
        if label not in {"가격·할인", "구성품·수량", "배송·교환·환불", "기타 특징"}
    }
    pending = None
    for i, (text, row) in enumerate(zip(texts, rows, strict=True)):
        if row.exclude or row.end or row.bundle or BREAK.search(text):
            pending = None
            continue
        physical = feature.intersection(row.topics)
        row = rows[i] = replace(
            row,
            attributes=tuple(sorted(physical)),
            linkable=bool(
                (
                    row.candidate
                    and (
                        row.subject
                        or row.unfinished
                        or any(
                            re.search(
                                re.escape(word)
                                + r"(?:말인데|이야기를해보면|에대해서는|말씀드리자면)(?:요)?$",
                                text,
                            )
                            for word in items[row.candidate - 1].subjects
                        )
                    )
                )
                or (
                    not row.candidate
                    and (physical or BRIDGE.fullmatch(text) or ASIDE.fullmatch(text))
                )
            )
            and not (
                ADDITION.search(text)
                or COUNTED.search(text)
                or row.candidate in sets
                or (row.topics and not physical)
            ),
        )
        if row.candidate:
            pending = None
            if row.start or row.candidate in sets or ADDITION.search(text) or COUNTED.search(text):
                continue
            if (
                row.subject
                and physical
                and (
                    len(physical) >= 2
                    or re.search(r"^(?:자|여기|지금|바로|제가|보시면)*(?:이|요)(?!전|따|후)", text)
                )
                and not re.search("다른|그건|저건|같은데|비슷", text)
            ):
                rows[i] = replace(row, start=True)
            elif (row.subject or row.unfinished) and not row.topics:
                pending = i
            continue
        if pending is None:
            continue
        source = rows[pending]
        if physical:
            # 질문이나 비교가 끼면 후보를 지우고, 눈앞의 상품을 가리킬 때만 즉시 연결한다.
            direct = re.search(
                r"^(?:자|지금|여기|제가|이렇게)*(?:이게|이건|이거|이제품|이상품|요거)", text
            )
            if i >= prefix:
                if direct and source.subject:
                    pos = max(prefix, pending)
                    rows[pos] = replace(rows[pos], candidate=source.candidate, start=True)
                elif pending < prefix and i - prefix < 3 and not rows[prefix].candidate:
                    rows[prefix] = replace(rows[prefix], previous_subject=source.candidate)
            pending = None
        elif row.topics or not (BRIDGE.fullmatch(text) or ASIDE.fullmatch(text)):
            pending = None


def evidence(
    products: list[str],
    details: list[Detail],
    lines: list[str],
    topics: list[str],
    context: list[str] | None = None,
    background: list[str] | None = None,
    recent: list[int] | None = None,
    *,
    catalog: list[str] | None = None,
) -> list[Evidence]:
    prefix = len(context or []) + len(background or [])
    lines = [*(background or []), *(context or []), *lines]
    items = [
        Item.from_product(name, detail) for name, detail in zip(products, details, strict=True)
    ]
    frequency = Counter(word for item in items for word in item.words)
    sets = [i for i, item in enumerate(items, 1) if SET.search(item.name)]
    names = {name for item in items for name in (item.name, item.core) if name}
    # 선택하지 않은 상품은 이름 안의 주제어만 거른다. 짧은 일반 명사까지 빼면 실제 설명이 사라진다.
    if catalog:
        names.update(name for raw in catalog if len(name := compact(raw)) >= 3)
    names_by_length = sorted(names, key=len, reverse=True)
    comparisons = tuple(
        word + suffix
        for item in items
        for word in item.subjects
        for suffix in ("보다", "만큼", "대비", "처럼", "에비")
    )

    def clause(text: str, lead: str = "") -> Evidence:
        if not text or _excluded(text) or any(phrase in text for phrase in comparisons):
            return Evidence(exclude=True)
        present = bool(PRESENT.search(text))
        previous = bool(PRESENT.search(lead))
        # 이름 속 '방수'나 '소프트'는 설명한 내용으로 세지 않는다.
        description = text
        for name in names_by_length:
            description = description.replace(name, "")
        if catalog and description != text and NAME_ONLY.fullmatch(description):
            return Evidence(exclude=True)
        matched = {key for key, pattern in RULES.items() if pattern.search(description)}
        if "식감" in description and "촉감" not in description:
            matched.discard("촉감·착용감")
        if QUANTITY.search(description):
            matched.add("구성품·수량")
        candidate, ambiguous = _identify(items, frequency, text, description, matched)
        if len(items) == 1 and items[0].name and FIRST_ONLY.fullmatch(text):
            candidate = 1
        # 세트 속 낱개를 세는 동안 그 낱개로 구매 대상을 바꾸지 않는다.
        # 배송비가 가격에 포함된다는 말만으로는 구성품을 설명한 것이 아니다.
        contents = (
            re.sub(r"(?:배송비|택배비|배송료)(?:가|를|는|도)?포함", "", description)
            if catalog
            else text
        )
        bundle = bool(CONTENTS.search(contents) or (ambiguous and "들어있" in text))
        if (
            SET.search(text)
            and len(sets) == 1
            and (bundle or (present and not candidate and not ambiguous))
        ):
            candidate = sets[0]
            ambiguous = False
        if bundle:
            matched.add("구성품·수량")
            if sets and candidate not in sets and not re.search("단품|따로|만보여", text):
                candidate = 0
            if ambiguous:
                candidate = 0
                ambiguous = False
        end = _finished(text, bool(matched))
        if ambiguous:
            # ‘이 냄비 설명을 마칩니다’는 여러 냄비 중 지금 소개하던 것에만 적용한다.
            possible = tuple(
                number
                for number, item in enumerate(items, 1)
                if end
                and any(
                    item.core.endswith(w)
                    and ("이" + w + "설명" in text or "이" + w + "소개" in text)
                    for w in item.words
                )
            )
            return (
                Evidence(end=True, end_candidates=possible) if possible else Evidence(exclude=True)
            )
        if not end and FINISH.search(text):
            return Evidence(exclude=True)
        declared = bool(
            candidate and _declaration(items[candidate - 1], text, bool(ORDER_LEAD.search(lead)))
        )
        labels = tuple(index for index, label in enumerate(topics, 1) if label in matched)
        return Evidence(
            candidate=candidate,
            start=bool(
                candidate
                and (present or previous or declared)
                and not end
                and (
                    candidate not in sets
                    or not bundle
                    or present
                    or previous
                    or items[candidate - 1].name in text
                )
            ),
            bundle=bundle,
            end=end,
            topics=labels[:3],
            allow_inference=bool(len(description) >= 5 and not INTRO_ONLY.search(description)),
        )

    rows: list[Evidence] = []
    texts = _catalog_words(items, lines)
    for i, text in enumerate(texts):
        if "?" in lines[i] or "？" in lines[i]:
            rows.append(Evidence(exclude=True))
            continue
        previous = (
            texts[i - 1]
            if i and not rows[-1].exclude and not rows[-1].end and not rows[-1].candidate
            else ""
        )
        handoff = HANDOFF.search(text)
        if handoff:
            # 뒤가 예고나 휴식일 때도 앞절에서 어느 상품을 마쳤는지 보존한다.
            before = clause(text[: handoff.end()])
            after = clause(text[handoff.end() :])
            rows.append(before if before.end and not after.start else after)
        else:
            rows.append(clause(text, previous))
    return _link(items, sets, texts, rows, topics, prefix, recent or [])
