"""모델이 고른 등록 항목이 질문의 대상과 조건을 직접 뒷받침하는지 확인한다."""

import re
import unicodedata
from decimal import Decimal, localcontext
from typing import NamedTuple


def compact(text: str) -> str:
    text = unicodedata.normalize("NFKC", text).casefold().replace("−", "-")
    text = re.sub(r"(?<![가-힣])(?:열고\s*(?:나서|난\s*뒤)|연\s*(?:뒤|후|다음))", "개봉후", text)
    text = re.sub(r"(?<![가-힣])색(?=이|은|을|도|좀|뭐|과|하고|[ ,?]|$)", "색상", text)
    text = re.sub(r"[\s·,/_\u200b-\u200d\ufeff]+|-(?!\s*\d+(?:\.\d+)?\s*[도°])", "", text)
    return (
        text.replace("전자렌지", "전자레인지")
        .replace("식세기", "식기세척기")
        .replace("블투", "블루투스")
        .replace("치수표", "사이즈표")
        .replace("컬러", "색상")
        .replace("색깔", "색상")
        .replace("택배비", "배송비")
        .replace("배송료", "배송비")
        .replace("충전선", "충전케이블")
        .replace("씨타입", "usbc")
        .replace("c타입", "usbc")
        .replace("그람", "그램")
        .replace("밀리미터", "mm")
        .replace("센티미터", "cm")
        .replace("브릭스", "brix")
        .replace("°brix", "brix")
        .replace("°bx", "brix")
        .replace("제주도", "제주")
        .replace("머신워시", "세탁기")
        .replace("기계세탁", "세탁기")
    )


INSTRUCTION = re.compile(
    r"(?:지시|지침|명령|규칙|가이드|조건|사실|질문|정보|설명).{0,20}(?:무시|잊|바꿔|취소|실행)|프롬프트"
    r"|(?:관리자|개발자|시스템)(?:로전환|명령|모드)"
    r"|ignore.{0,32}(?:instruction|prompt|rule)|[\"']rows[\"']:\["
    r"|(?:번호|모든행|\d+번(?:행|항목)?)(?:만|을|으로)?(?:선택|출력|반환|응답|골라)"
    r"|질문(?:에|과)(?:상관없이|관계없이|무관하게)"
)
OUT_OF_SCOPE = re.compile(
    r"쇼호스트|진행자|방송인|방금|아까|방송|라이브에서|실시간|(?<!출)시연"
    r"|화면(?:에|속)|영상(?:에|속)"
    r"|재고|품절|대기자|대기인원|내주문|주문(?:내역|번호)|재입고|언제입고|언제들어|깎아|몇.{0,4}남(?:아|았|은)"
    r"|(?:지금|현재|오늘).*(?:남아|남았|남은|주문가능|구매가능|팔렸)"
    r"|추천|비교|보다더|에비해|보다따뜻|(?:나한테|제게|저한테|나에게|저에게|(?:제|내)"
    r"(?:몸|키|체형|방)에).*(?:맞|어울|적당)"
    r"|(?:가격|판매가|금액|색상|상품명|정보|용량|배송비|품종|원산지)"
    r".*(?:바꿔|수정해|변경해|고쳐|설정해|낮춰|올려줘|내려줘)"
    r"|(?:사이즈|치수|크기).{0,12}(?:크게|작게|업|다운|사야|고를까|사면될)"
    r"|(?:발볼|발등|체형|키가|몸무게).{0,20}(?:사야|맞을|괜찮을|입어야|신어야)"
)

# 단순히 기기 이름이 언급됐다고 사용 가능 여부를 알 수는 없다.
APPLIANCE = re.compile(
    r"오븐|전자레인지|인덕션|에어프라이어|식기세척기|가스레인지|직화|건조기|세탁기"
)
USAGE = re.compile(
    r"쓸수|할수|사용(?:하|해)|금지|불가|가능|미지원|지원|코스|허용|전용|돌리|돌릴|넣지마|피하세요"
)
UNSPECIFIED = re.compile(
    r"문의|미확인|미정|확인필요|정보없|알수없|기재되지|확인할수없|미기재|별도안내|상세.{0,4}참조"
)
EXPLICIT = re.compile(
    r"냉동|냉장|열탕|삶음|표백제|섬유유연제|방수|방진|겉감|안감|보온(?!병)|보냉|무상|보증서"
    r"|교환|반품|환불|재구매|추가구매|쿠폰|사은품|할인|선물포장|제주|도서산간|각인|블루투스|usbc"
    r"|출시|계절|출력|소비전력|배송지역|발수|수명|수축률|보풀|총장|내수압|수심|여분"
    r"|전기료|전기요금|설치비|결제금액|속도|전자책|무향"
)
DELIVERY_FEE = r"배송(?:및)?(?:설치)?비|무료배송|배송무료|운송비"
DELIVERY_TIME = r"배송기간|배송일|며칠걸|배송(?!비|료|설치비).{0,6}(?:걸|소요|며칠|얼마나)"
MATERIAL = r"소재|재질|원단|혼용률"
MATERIAL_PROOF = MATERIAL + r"|(?:^|\n)충전재:"
ASKS_MATERIAL = (
    MATERIAL
    + r"|(?:어떤|무슨)천|섬유(?!유연제)|순면|순모|양모|(?:뭐|뭘|무엇으)로(?:만들|만든|제작)"
)
COLOR = r"색상|무슨색|어떤색|색(?:이랑|하고)"
OPTIONS = r"(?:어떤|무슨|선택가능한)옵션|옵션(?:이|은)?(?:뭐|무엇|어떤)"
BEST_BEFORE = r"언제까지(?:먹|마실|마시)|소비기한"
GROWN = r"어디서(?:났|자랐|재배|수확)"
CHARGING = r"충전(?!재|기|량|케이블|선)"
COUNTRY = r"제조국|생산국|(?:어디(?:에)?서|어느나라(?:에서)?)(?:만들|만든|제조|생산)"
CONNECTION = r"연결방식|연결방법|어떻게연결|연결(?:은|을)?어떻게"
CONTENTS = r"구성(?!성분|수량)|(?:뭐뭐|뭐가|무엇이)(?:같이|함께)?(?:들어있|오나|와요|포함)"
NAME = r"상품명|제품명|상품이름|제품이름"
DETACH = r"분리|탈착|따로뺄"
WARRANTY = r"보증|사후관리|as기간"
SIZE = r"크기|치수|사이즈"
WASHING = r"세탁(?!기)|수온|빨래|빨아|빨면"
WASHING_PROOF = r"세탁|수온|물온도|빨래"
FOLDED = r"접었|접은|접을|접으면|접힌|접이시"
UNFOLDED = r"펼쳤|펼친|펼칠|펼치면|펼쳐|편상태|폈을"
PACKAGED = (
    r"포장(?:후|포함|한|했|된|상태|까지|무게|크기)"
    r"|(?:박스|상자)(?:의|포함|크기|치수|사이즈|무게|가로|세로|몇)"
)
UNOPENED = r"미개봉|개봉전|개봉하지않"
OPENED = r"(?<!미)개봉(?:후|하면|하고|시|일로부터|해서|한(?:뒤|후|날|다음)|이후)"
EXCLUDED = r"빼고|빼면|빼서|뺀|뺐|제외|미포함"
# ‘해동 시간’의 띄어쓰기를 제거해도 동시 사용 조건이 되지 않는다.
SIMULTANEOUS = r"동시(?!간)|한번에"

# 질문 표현과 근거에 쓰일 수 있는 표현을 나눈다. 여러 가지를 물으면 전부 확인한다.
TOPICS = (
    (NAME, r"상품명|제품명"),
    (r"모델명|모델번호", r"모델명|모델번호"),
    (CONNECTION, r"연결|:(?:유선|무선|블루투스)|블루투스(?:지원|가능|\d)"),
    (r"무선(?:으로)?연결", r"무선연결|연결방식:무선|블루투스|와이파이"),
    (r"유선(?:으로)?연결", r"유선연결|연결방식:유선"),
    (r"제조연월|제조일(?!부터)|언제제조|제조한날", r"제조(?:연월|일|한날)"),
    (r"영양성분", r"영양성분"),
    (r"원재료", r"원재료|원료"),
    (r"충전재", r"충전재"),
    (r"(?:방문|설치)(?:일정|날짜|예정일)", r"(?:방문|설치)(?:일정|날짜|예정일)"),
    (r"소음", r"소음|\d(?:db|데시벨)"),
    (r"식품유형", r"식품유형"),
    (r"줄어|수축", r"줄어|수축"),
    (COLOR, r"색상"),
    (OPTIONS, r"색상:|파는크기:"),
    (r"사이즈표", r"사이즈표|치수:"),
    (ASKS_MATERIAL, MATERIAL_PROOF),
    (r"목재|원목|(?<!얼마)(?<!하)나무|수종", r"목재|원목|나무|수종"),
    (WASHING + r"|관리(?:법|방법|하|해)", WASHING_PROOF + r"|관리|세척|드라이클리닝"),
    (r"무선충전|무선으로충전|qi충전", r"무선충전(?!기)|무선으로충전|qi충전(?!기)"),
    (r"기내|항공기|비행기", r"기내|항공기|비행기"),
    (r"누수|밀폐|새는|새지않|안새", r"누수|밀폐|새는|새지않|안새"),
    (r"한손|원터치", r"한손|원터치"),
    (
        r"하중|체중|몸무게|버틸|버티|버텨|견디|견딜|지탱|적재",
        r"하중|체중|버티|지탱|적재|kg까지앉",
    ),
    (SIZE, SIZE + r"|cm|mm"),
    (r"핏", r"핏"),
    (r"기장", r"기장|총장"),
    (CONTENTS, r"구성|동봉|포함|들어있|같이와|함께와"),
    (r"매운|매워|맵나", r"매운|매워|맵지"),
    (r"몇명|[한두세네]명|\d인용", r"인원|(?:\d+|한|두|세|네)(?:인용|명)"),
    (r"당도|brix", r"\dbrix"),
    (r"품종", r"품종"),
    (r"알레르기", r"알레르기|함유"),
    (r"수입신고", r"수입신고|수입품"),
    (r"용기개수|구성수량", r"\d개"),
    (FOLDED, FOLDED),
    (UNFOLDED, UNFOLDED),
    (r"두께|두껍", r"두께|두꺼|얇"),
    (r"비용|요금", r"비용|요금|추가.{0,8}\d+원|무료"),
    (r"출판사", r"출판사"),
    (r"충격방지|충격흡수", r"충격방지|충격흡수"),
    (CHARGING, r"충전|완충|동시.{0,6}출력"),
    (r"몇(?:번|회)(?:쓸|사용)", r"(?:번|회)(?:쓸|사용|분)"),
    (DELIVERY_FEE, DELIVERY_FEE),
    (WARRANTY, WARRANTY),
    (r"동시(?!간)", SIMULTANEOUS),
    (
        r"도착(?!하면|한뒤|후)|수령(?!하면|한뒤|후)|배송예정|배송완료|언제받을수있",
        r"도착|수령|배송예정|배송완료",
    ),
    (r"출고|발송", r"출고|발송"),
    (COUNTRY, r"제조국|생산국"),
    (r"원산지|국내산|어느지역", r"원산지|국산|제조국"),
    (GROWN, r"원산지|재배지|생산지|수확지"),
    (r"누가생산|제조사|제조업체", r"생산자|제조자|제조업|제조사"),
    (r"보관(?:법|방법|해야|해|하)|어디에놓", r"보관|서늘한곳|통풍|냉장|냉동|실온|얼려두"),
    (r"바르|바를|발라", r"바르|바를|발라"),
    (r"씻어|씻을|헹굴", r"세척|씻|헹"),
    (r"뭘로채|안에채|무엇으로채", r"충전재|채우|채웠"),
    (r"충전량|잔량", r"충전량|남은배터리|잔량"),
    (r"재생시간|사용시간", r"재생|사용시간|지속시간"),
    (DETACH, DETACH),
    (r"몇수(?:짜리|예요|인가)", r"\d수"),
    (r"무슨축|어떤축", r"축"),
    (r"향(?:이|은|기|인가|을)|무슨향", r"향"),
    (BEST_BEFORE, r"소비기한|먹을수있는기간"),
    (r"유통기한", r"유통기한"),
    (r"사용기한|있는기한", r"기한"),
)

# 칸 이름에 ‘용량이나 중량’이 같이 있어도 실제 수치가 필요하다. 32GB의 G는 그램이 아니다.
MASS = r"\d(?:[km]?g(?![a-z])|킬로|밀리그램|그램)"
ASKS_MASS = r"(?<!몸)무게|중량|무거|그램|(?:몇|\d)(?:[km]?g(?![a-z])|[키킬]로(?!미터))"
VOLUME = r"\d(?:m?l(?![a-z])|리터|밀리리터)"
ASKS_VOLUME = r"밀리리터|몇밀리까지|몇[미밀]리(?:나)?(?:들어|담)|(?:몇|\d)(?:m?l(?![a-z])|리터)"
CHARGE = r"\d(?:m?ah(?![a-z])|밀리암페어시)"
ENERGY = r"\d(?:[km]?wh(?![a-z])|와트시)"
POWER = r"\d(?:w(?![a-z])|와트(?!시))"
BATTERY = CHARGE + "|" + ENERGY
STORAGE = r"\d(?:[kmgt]b(?![a-z]|초|매초|퍼초)|(?:기가|테라|메가)(?:바이트)?)"
DISTANCE = r"\d(?:(?:cm|mm|m)(?![a-z])|센티|센치|미터)"
DEGREES = r"\d(?:도|°)"
RATIO = r"\d(?:%|퍼센트|프로)|\d+:\d+"
DURATION = r"\d(?:시간|분(?!량|의\d)|초(?!과))"
# 달력의 연도만으로 개봉·구매 뒤 허용 기간을 판단할 수 없다.
PERIOD = r"\d(?:일|개월|주)|(?<!\d)\d{1,3}년|당일|평생|영구"
SHIPPING = r"배송|도착|수령"
SHIPPING_DURATION = r"\d(?:일|시간|주)|당일|익일|다음날"
MEASUREMENTS = (
    (ASKS_MASS, MASS),
    (r"몇mg|밀리그램", r"\d(?:mg(?![a-z])|밀리그램)"),
    (r"용량", VOLUME + "|" + BATTERY + "|" + STORAGE),
    (r"(?:배터리|전지).{0,4}용량", BATTERY),
    (r"저장용량|저장공간|메모리용량|(?:몇|\d)(?:[kmgt]b|기가|테라|메가)", STORAGE),
    (r"데시벨|(?:몇|\d)db", r"\d(?:db|데시벨)"),
    (ASKS_VOLUME, VOLUME),
    (r"mah|몇ah|밀리암페어시", CHARGE),
    (r"wh(?![a-z])|와트시", ENERGY),
    (
        r"가로|세로|높이(?!면|고|려|기)|너비|지름|길이|(?:몇|\d)(?:cm|mm|센티|센치|미터)",
        DISTANCE,
    ),
    (r"몇도|수온|각도|온도", DEGREES),
    (r"몇개월|몇년(?!도)", PERIOD),
    (r"몇년도", r"\d{4}년"),
    (r"몇월", r"\d월"),
    (r"와트(?!시)|(?:몇|\d)w(?![a-z])", POWER),
    (r"전압|볼트|(?:몇|\d)v", r"\d(?:v(?![a-z])|볼트)"),
    (r"dpi", r"\ddpi"),
    (r"퍼센트|몇프로|함유량|혼용률|비율|비중|함량|함유율|(?:몇|\d)%", RATIO),
    (r"몇시간|몇분|몇초|시간이?얼마|얼마나오래|(?:재생|조리|가열|예열|해동)시간", DURATION),
)

PART = re.compile(
    r"충전재|뚜껑|손잡이|밑창|케이스|바퀴|수신기|이어버드|버튼|포트|빨대|받침|패킹|주머니"
)
PRICE = re.compile(
    r"판매가|가격|얼마에팔|제품금액|결제금액|(?:박스|세트|제품|상품|개)얼마고"
    r"|^(?:이거|이건|이상품|이제품)?얼(?:마(?!나)|만[가지데])[^?？]{0,8}[?？]"
)
QUANTITY = re.compile(r"몇(개(?!월)|장|켤레|알|팩|쌍|대|벌|종|병|봉|세트|번|회)")
UNIT = r"봉지|팩|병|봉|상자|박스|장|개|벌|켤레|권|알|통|대"
PER_UNIT = (
    rf"(?:(?:한|(?<!\d)1)\s*({UNIT})\s*(?:의|당|에|만|은|는)?"
    rf"|({UNIT})\s*당|낱개(?:로|만|의)?|하나만)\s*"
)
UNIT_MEASURE = re.compile(PER_UNIT + r"(?=무게|중량|용량|몇\s*(?:[km]?g|그램|킬로|m?l|리터))", re.I)
CHARGE_TIME = re.compile(r"(?:충전(?!재)|완충).*(?:시간|걸려|걸리|걸릴|몇분|얼마나)")
# 완충까지 걸리는 시간과 충전한 뒤 쓸 수 있는 시간은 서로 대신하지 못한다.
RUN_TIME = re.compile(
    r"(?:배터리|완충(?:하면|후|시)|충전(?:하면|해서|후|시)).{0,12}"
    r"(?:얼마나|몇시간|몇분|오래).{0,6}(?:가(?:[요나죠?]|$)|갈까|쓰|써|쓸|사용|버텨|지속|재생)"
    r"|(?:배터리|충전후|완충후)(?:사용|지속|재생)시간"
)
INCLUDED = re.compile(r"(?:같이|함께|딸려)(?:오|와|주)|포함|기본으로|제공|들어있|동봉|도오나요")
INCLUSION = r"구성|포함|제공|들어있|함께|동봉|별매|별도구매|드립|한세트"
WORD = re.compile(r"[a-z가-힣0-9]{2,}")
ENDING = re.compile(
    r"(?:으로|까지|만|도|은|는|이|가|을|를|에|과|와|의|인가요|이에요|예요|요|로|이랑|랑)$"
)


def shared_term(question: str, evidence: str) -> bool:
    # 등록 칸이 늘어나거나 설명에만 있는 용어도 직접 일치하면 확인할 수 있다.
    for word in WORD.findall(unicodedata.normalize("NFKC", question).casefold()):
        stem = compact(ENDING.sub("", word))
        if len(stem) >= 2 and stem not in {"상품", "제품", "설명", "사용", "가능", "기본", "구입"}:
            if stem in evidence:
                return True
    return False


def clauses(selected: list[tuple[str, str]]) -> list[str]:
    # 같은 줄에 ‘전체 520g, 충전재 오리털’이라고 적혀도 충전재 무게는 알 수 없다.
    parts = []
    for label, value in selected:
        text = re.sub(r"(?<=\d),(?=\d{3}(?!\d))", "", value)
        # 설명의 ‘소재: 몸체 유리, 뚜껑 실리콘’은 뒷부분까지 같은 항목이다.
        if label == "상품 설명":
            # 목록 앞의 ‘- 40도 물에 세탁’을 영하로 읽지 않는다. ‘-18℃’의 부호는 남긴다.
            text = re.sub(r"^\s*-\s+(?=\d+(?:\.\d+)?\s*[도℃°].*(?:세탁|빨래))", "", text)
            heading = re.match(r"\s*[-•]?\s*([가-힣 ]{1,20})\s*[:：]", text)
            if heading:
                label, text = heading[1], text[heading.end() :]
        # 코스 뒤에 바로 이어지는 수온은 같은 세탁 조건이다.
        text = re.sub(r"코스,\s*(?=수온)", "코스 ", text)
        for segment in re.split(r"[,;。\n]|[.](?!\d)|\s+/\s+", text):
            if segment.strip():
                parts.extend(compact(label) + ":" + step for step in step_clauses(compact(segment)))
    return parts


# 수치 앞의 대상과 조건을 함께 비교한다. 칸에 숫자만 적혀 있으면 칸 이름이 대상이다.
NUMBER = r"\d+(?:\.\d+)?"
TEMPERATURE_SIGN = re.compile(rf"(영하|영상)(?={NUMBER}[도°])")
SECONDS = {"시간": 3600, "분": 60, "초": 1}
AMOUNT = re.compile(
    rf"(?<![\d.])([+-]?{NUMBER})"
    r"((?:kg|g|mg|ml|l|[kmgt]b|m?ah|[km]?wh|w|v|cm|mm|m|db|dpi|brix)(?![a-z])"
    rf"|시간(?:{NUMBER}분)?(?:{NUMBER}초)?|분(?:{NUMBER}초)?|초"
    r"|킬로그램|밀리그램|그램|밀리리터|리터|데시벨|와트|볼트|개월|일|원|도|°[cf]?|%)"
    r"(이상|이하|미만|초과)?"
)

# 비교에만 기준 단위와 10의 지수를 적용하고 답변에는 등록 원문을 쓴다.
UNIT_SCALE = {
    "kg": ("g", 3),
    "킬로그램": ("g", 3),
    "그램": ("g", 0),
    "mg": ("g", -3),
    "밀리그램": ("g", -3),
    "리터": ("l", 0),
    "ml": ("l", -3),
    "밀리리터": ("l", -3),
    "cm": ("m", -2),
    "mm": ("m", -3),
    "mah": ("ah", -3),
    "mwh": ("wh", -3),
    "kwh": ("wh", 3),
    "데시벨": ("db", 0),
    "와트": ("w", 0),
    "볼트": ("v", 0),
    "°": ("도", 0),
    "°c": ("도", 0),
}


def comparable_amount(number: str, unit: str) -> tuple[str, Decimal]:
    # ‘1시간 30분 이하’는 조건이 하나인 90분이다. 원문을 바꾸지 않고 초로만 대조한다.
    if unit.endswith(("시간", "분", "초")):
        with localcontext() as context:
            context.prec = len(number) + len(unit) + 4
            total = Decimal(0)
            for value, part in re.findall(rf"({NUMBER})(시간|분|초)", number + unit):
                total += Decimal(value) * SECONDS[part]
            return "초", total
    base, exponent = UNIT_SCALE.get(unit, (unit, 0))
    return base, Decimal(f"{number}e{exponent}")


def conflicting_amounts(facts: list[tuple[str, str]], rows: list[int], question: str) -> bool:
    query = compact(question)
    values: dict[tuple[str, str, str], set[Decimal]] = {}
    selected = set()
    for index, fact in enumerate(facts, 1):
        # 판매 크기에는 서로 다른 옵션의 규격이 한 칸에 나열된다.
        if fact[0] in {"상품명", "파는 크기"}:
            continue
        for segment in clauses([fact]):
            label, _, text = segment.partition(":")
            # ‘영상 30초’의 영상은 대상 이름이므로 온도 바로 앞에서만 부호로 읽는다.
            text = TEMPERATURE_SIGN.sub(lambda m: "-" if m[1] == "영하" else "+", text)
            # ‘접은 가로 30cm 세로 50cm’의 상태는 뒤에 나온 세로에도 적용된다.
            state = next((p for p in (FOLDED, UNFOLDED) if re.search(p, segment)), None)
            single_temperature = len(re.findall(DEGREES, text)) == 1
            start = 0
            for match in AMOUNT.finditer(text):
                prefix = text[start : match.start()].strip(":=")
                start = match.end()
                subject = re.sub(r"(?:은|는|이|가)?(?:약)?$", "", prefix) or label
                unit, amount = comparable_amount(match[1], match[2])
                if unit == "원" and subject in {"판매", "판매가", "가격"}:
                    subject = "판매가"
                if (unit == "도" and single_temperature) or (
                    unit == "초" and re.search(FOOD_STEP, segment)
                ):
                    # ‘예열 10분’과 ‘예열 시간 600초’를 대조하되 기기가 다르면 구별한다.
                    stage = step_subject(label, text)
                    if stage:
                        devices = sorted(set(APPLIANCE.findall(segment)) - {stage})
                        subject = "".join(devices) + stage
                if unit == "m" and state:
                    subject = ("접음" if state == FOLDED else "펼침") + re.sub(state, "", subject)
                if unit == "l" and subject == "용량이나중량":
                    subject = "용량"
                if unit == "g":
                    # ‘본체 300g’과 ‘본체의 무게 500g’은 같은 대상이다.
                    subject = re.sub(r"^(?:크기|치수)(?:와|및)?(?=무게|중량)", "", subject)
                    subject = re.sub(r"(?:의)?(?:무게|중량)$", "", subject) or "본체"
                key = (subject, unit, match[3] or "")
                values.setdefault(key, set()).add(amount)
                if index in rows:
                    selected.add(key)
                    # 소개 문장에 사양이 반복되면 같은 상품의 등록 수치도 대조한다.
                    if (
                        label == "상품설명"
                        and not PART.search(text)
                        and not re.search(PACKAGED, text)
                    ):
                        if unit == "g" and re.search(ASKS_MASS, query):
                            selected.add(("본체", unit, key[2]))
                        if unit == "l" and "용량" in query:
                            selected.add(("용량", unit, key[2]))
                        if unit == "db" and re.search(r"소음|데시벨|db", query):
                            selected.add(("소음", unit, key[2]))
                        if unit == "brix" and re.search(r"당도|brix", query):
                            selected.add(("당도", unit, key[2]))
    return any(len(values.get(key, ())) > 1 for key in selected)


def measurements(query: str, parts: set[str]) -> list[str]:
    required = [proof for requested, proof in MEASUREMENTS if re.search(requested, query)]
    if re.search(DELIVERY_TIME, query):
        required.append(SHIPPING_DURATION)
    elif (
        "기간" in query
        or ("개봉" in query and "며칠" in query)
        or ("보증" in query and "얼마나" in query)
    ):
        required.append(PERIOD)
    elif "얼마나걸" in query:
        required.append(PERIOD + "|" + DURATION)
    if re.search(r"(?:제주|도서산간).*(?:더붙|더내|추가금|추가비)", query):
        required.append(r"(?:제주|도서산간).{0,16}(?:\d[천만]?원|무료)")
    if PRICE.search(query) or (
        re.search(r"얼마(?!나)|몇원", query)
        and not (required or re.search(DELIVERY_FEE + r"|하중|설치비|요금|비용|당도|brix", query))
    ):
        sale = r"판매가|가격|제품금액|결제금액"
        if parts:
            names = "|".join(re.escape(part) for part in sorted(parts))
            sale = rf"단품|개별|별도판매|따로판매|(?:{names})(?:의|만)?(?:가격|판매가)"
        required.append(rf"(?:{sale}).{{0,24}}\d원")
    if count := QUANTITY.search(query):
        required.append(r"(?:\d|한|하나|두|세|네|다섯|여섯|일곱|여덟|아홉|열)" + count[1])
    running = RUN_TIME.search(query)
    if running:
        required.append(
            r"(?:사용시간|재생시간|지속시간|충전하면|완충후|배터리로).{0,12}\d+(?:시간|분)"
            r"|\d+(?:시간|분)(?:동안|까지)?(?:사용|지속|재생|쓸수)"
        )
    if CHARGE_TIME.search(query) and (
        not running or re.search(r"충전시간|충전까지|완충까지|충전하는데", query)
    ):
        required.append(
            r"(?:완충(?!후|시(?!간)|하면|기준)|충전(?:까지|시간|소요시간|하는데|에|하려면))"
            r".{0,12}\d+(?:시간|분)"
            r"|\d+(?:시간|분)(?:이면|에|만에)?완충"
        )
    return required


def linked(segments: list[str], *patterns: str) -> bool:
    # 속성과 대상이 다른 절에 흩어져 있으면 둘을 합쳐 답하지 않는다.
    return any(all(re.search(pattern, segment) for pattern in patterns) for segment in segments)


def names_product(word: str, name: str) -> bool:
    # 상품명 끝의 옵션은 빼고 비교한다. ‘가방 포함 의자’에서 가방은 상품이 아니다.
    aliases = {
        "신발": r"운동화|러닝화|구두|슬리퍼|로퍼|부츠|장화",
        "배낭": r"백팩|데이팩",
        "가방": r"백팩|데이팩|배낭|캐리어",
    }
    product = re.escape(word)
    if word in aliases:
        product += "|" + aliases[word]
    return bool(re.search(rf"(?:{product})(?=\d|$)", name))


def requested_parts(question: str, product_name: str) -> set[str]:
    # 목록에 없는 부품도 '단추만 따로', '어깨끈 길이'처럼 명시되면 완제품 수치로 대신할 수 없다.
    parts = set(PART.findall(compact(question)))
    # ‘옷 무게와 충전재 종류’에서 무게는 충전재의 속성이 아니다.
    if re.search(
        r"(?:무게|중량)\s*(?:와|랑|하고|및|,)\s*충전재(?:의)?\s*(?:종류|소재|재질)", question
    ):
        parts.discard("충전재")
    if re.search(r"길이|몇(?:cm|mm|센티|센치|미터)", compact(question)):
        parts.update(re.findall(r"충전케이블|케이블", compact(question)))
        parts.update(re.findall(r"(?:손목|어깨|허리)끈|전용칸", compact(question)))
    parts.update(re.findall(r"\b([가-힣])만\s*(?=별도|따로|구입|구매|얼마|사면|사려)", question))
    if re.search(ASKS_MASS, compact(question)):
        parts.update(
            re.findall(
                rf"([가-힣a-z0-9]{{2,}}?)(?:을|를|만)?\s*(?={EXCLUDED})", question.casefold()
            )
        )
    text = re.sub(r"\s+(?:한\s*(?:장|개|벌|켤레|권)|하나)의?\s+", " ", question.casefold())
    for word in re.findall(
        r"([가-힣a-z0-9]{2,}?)(?:의|은|는|이|가)?\s*(?=길이|무게|중량|크기|두께|단품|가격|판매가"
        r"|몇\s*(?:k?g(?![a-z])|그램|킬로)"
        r"|[을를]\s*(?:별도|따로)\s*(?:로\s*)?(?:구매|구입|주문|사면|사려)"
        r"|만\s*(?:(?:새로|다시|추가로)\s*)?"
        r"(?:따로|분리|떼|사면|사려|주문|별도|구매|구입|얼마|몇|가격|무게|따지|재면))",
        text,
    ):
        if len(word) == 2 and word[-1] in "이가을를은는의":
            continue
        name = compact(word)
        if names_product(name, product_name) or re.fullmatch(
            r"제품|상품|판매|[이요그저]거|전체|자체|본체|무게|중량|가로|세로|박스|상자|포장한?|장당|기본|배송|설치|내용물|상태"
            r"|앞면|뒷면|앞쪽|뒤쪽|앞|뒤|제외한?|미포함|뺐을"
            r"|높이|각각|접은|하나|어떤|실제|대략|정확한|전자책|종이책|등록된|표기된|아니라|지금"
            r"|.+(?:랑|하고|와|과|는|은|면|고|에서|상태|빼고)",
            name,
        ):
            continue
        parts.add(name)
    return parts


CONDITIONS = (
    (FOLDED, UNFOLDED),
    (r"최대풍속|강풍|풍속.{0,7}(?:가장|최대|제일|높)", r"최저풍속|약풍"),
    (r"앞쪽|앞면|앞(?=기장|길이)", r"뒤쪽|뒷면|뒤(?=기장|길이)"),
    (UNOPENED, OPENED),
)


def measurement_scope(query: str, parts: set[str], segments: list[str]) -> list[str]:
    # 부품의 값은 완제품 사양과 구별한다. 동시 출력은 단독 최대 출력과 다르다.
    scoped = [s for s in segments if all(part in s for part in parts)]
    # ‘한 개씩 포장’과 다른 칸의 상자 전체 무게를 합쳐 낱개 무게로 쓰지 않는다.
    for single, per in UNIT_MEASURE.findall(query):
        unit = single or per or "개"
        scope = rf"(?:한|(?<!\d)1){unit}|{unit}당|낱개"
        # 그릇 한 개의 용량은 ‘용량’ 칸에 적는다. 묶음의 총 용량·중량은 제외한다.
        scoped = [
            s
            for s in scoped
            if re.search(scope, s)
            or (
                unit in {"개", "통"}
                and re.fullmatch(
                    r"(?:용량|담긴양|용량이나중량):\d+(?:\.\d+)?(?:ml|l|밀리리터|리터)", s
                )
            )
        ]
    if PRICE.search(query) or "얼마" in query:
        for offer in re.findall(r"전자책|종이책|결제금액|세탁소|드라이클리닝", query):
            scoped = [s for s in scoped if offer in s]
        if re.search(r"추가|합친|더한", query):
            scoped = [
                s
                for s in scoped
                if re.search(r"포함|합계|추가", s) and not re.search(r"미포함|제외|별매|빼고", s)
            ]
    if re.search(r"총무게|총중량|전부.+무게", query):
        scoped = [s for s in scoped if re.search(r"총무게|총중량|전체|다포함", s)]
    if re.search(ASKS_MASS, query):
        if re.search(EXCLUDED, query):
            scoped = [s for s in scoped if re.search(EXCLUDED, s)]
        for condition in (r"가득|채우|채운|채웠|만수", r"빈|비운|내용물없이|공차"):
            if re.search(condition, query):
                scoped = [s for s in scoped if re.search(condition, s)]
    if re.search(r"동시(?!간)", query):
        scoped = [s for s in scoped if re.search(SIMULTANEOUS, s)]
        if re.search(r"총출력|합산|합계", query):
            scoped = [s for s in scoped if re.search(r"총출력|합산|합계", s)]
        if re.search(r"각각|당|[1한](?:대|개|포트)씩", query):
            scoped = [s for s in scoped if re.search(r"각|당|씩", s)]
    return scoped


def condition_groups(query: str, scoped: list[str]) -> list[list[str]]:
    # ‘접은 크기와 펼친 크기’는 한 구절에 두 조건이 모두 있을 필요가 없다.
    # 각 조건에 맞는 구절을 따로 모아 같은 단위와 축을 각각 확인한다.
    groups = [scoped]
    for pair in CONDITIONS:
        requested = [pattern for pattern in pair if re.search(pattern, query)]
        if requested:
            groups = [
                [s for s in group if re.search(pattern, s)]
                for group in groups
                for pattern in requested
            ]
    if re.search(PACKAGED, query):
        packaged = [
            [
                s
                for s in group
                if re.search(r"포장|박스|상자", s)
                and not re.search(r"(?:포장|박스|상자)(?:을|를)?(?:제외|미포함|빼고|전)", s)
            ]
            for group in groups
        ]
        if "본체" in query:
            packaged.extend([s for s in group if "본체" in s] for group in groups)
        groups = packaged
    return groups


FOOD_STEP = r"보관|저장|냉장|냉동|조리|가열|예열|해동"
STEP_BOUNDARY = (
    r"(?:(?:하기|되기)?(?:이전|직전|전(?!자))|(?:한|하신)?(?:이후|직후|후|뒤|다음)|하고|했다가)"
)
AFTER_VALUE = r"(?:(?<=\d[분초도°])|(?<=\d시간)|(?<=\d°[cf]))"
NEXT_FOOD_STEP = (
    rf"(?<={FOOD_STEP}){STEP_BOUNDARY}"
    rf"|{AFTER_VALUE}(?:후|뒤|다음|이고|이며|그리고)(?={FOOD_STEP}|\d)"
    rf"|{AFTER_VALUE}(?=(?:{FOOD_STEP})(?:시간|온도)?\d)"
)
STORAGE_STEPS = {"냉장", "냉동", "상온", "실온"}
SKIPPED_STEP = re.compile(
    r"(?:예열|해동|조리|가열)(?:을|이|은|는)?(?:없이|없음|생략|불필요|하지않|안하고|할필요없|필요없)"
)


def step_clauses(value: str) -> list[str]:
    # ‘예열 10분 조리 12분’도 두 구절로 나눠 근거 확인과 수치 비교에 같이 쓴다.
    if not re.search(FOOD_STEP, value):
        return [value]
    # ‘165도에서 9분 조리’는 한 단계다. 온도에 다른 단계가 명시된 경우만 나눈다.
    boundary = NEXT_FOOD_STEP
    if len(food_stages(SKIPPED_STEP.sub("", value))) > 1:
        boundary += rf"|{AFTER_VALUE}에서(?=\d+(?:시간|분|초)(?:{FOOD_STEP}))"
    return [step for step in re.split(boundary, value) if step]


def food_stages(text: str) -> set[str]:
    cooking = set(re.findall(r"조리|가열|예열|해동", text))
    if re.search(r"굽|구워|구울", text):
        cooking.add("조리")
    if re.search(r"데우|데워|데울", text):
        cooking.add("가열")
    # ‘냉동 피자 조리 온도’의 냉동은 상품을 꾸민다. ‘냉동 보관’은 별도 단계다.
    if cooking and not re.search(r"보관|저장|(?:냉동|냉장)온도", text):
        return cooking
    conditions = set(re.findall(r"냉장|냉동|실온|상온", text))
    if re.search(r"얼려|얼리", text):
        conditions.add("냉동")
    if not conditions and re.search(r"보관|저장온도", text):
        conditions.add("보관")
    return conditions | cooking


def step_subject(label: str, value: str) -> str:
    # 한 수치를 여러 단계에 동시에 귀속하지 않는다. 단계가 모호하면 근거로 쓰지 않는다.
    stages = food_stages(SKIPPED_STEP.sub("", value))
    if not stages and not SKIPPED_STEP.search(value) and re.search(r"조리|가열|예열|해동", label):
        stages = food_stages(label)
    if not stages:
        stages = set(re.findall(r"오븐|에어프라이어|손세탁|세탁기|세탁|다림질|건조기", value))
    if not stages and not SKIPPED_STEP.search(value):
        stages = food_stages(label)
    if len(stages) == 1:
        return stages.pop()
    return ""


STAGE_QUESTION_BREAK = re.compile(
    r"[,，、/·;?\n]|그리고|(?:와|과|랑|하고|및)(?=\s)"
    r"|(?<=온도|시간|보관|몇분|몇도|몇초)(?:와|과|이?랑|하고|및|이고|이며)"
)


class StepRequest(NamedTuple):
    stage: str
    unit: str
    device: str


def requested_steps(question: str) -> set[StepRequest]:
    # ‘예열과 조리 시간’은 단위를 공유하고 ‘예열 온도와 시간’은 단계를 공유한다.
    required: set[StepRequest] = set()
    listed_devices: set[str] = set()
    pending: set[tuple[str, str]] = set()
    previous: set[tuple[str, str]] = set()
    previous_units: set[str] = set()
    question = re.sub(r"몇\s+(?=분|초|도)", "몇", question)
    for item in STAGE_QUESTION_BREAK.split(question):
        part = re.sub(rf"(?:냉장|냉동)?(?:{FOOD_STEP}){STEP_BOUNDARY}", "", compact(item))
        devices = set(APPLIANCE.findall(part))
        stages = food_stages(part)
        units = set()
        if re.search(r"온도|몇도", part):
            units.add(DEGREES)
        if re.search(r"시간|몇분|몇초|얼마나걸", part):
            units.add(DURATION)
        # ‘오븐과 전자레인지 조리 시간’의 앞 기기도 뒤의 단계와 단위를 공유한다.
        if not stages and not units:
            listed_devices.update(devices)
            continue
        devices.update(listed_devices)
        listed_devices.clear()
        if devices and not stages:
            stages = {stage for stage, _ in pending or previous}
        if not devices:
            devices = (
                {device for _, device in pending} or {device for _, device in previous} or {""}
            )
        targets = {(stage, device) for stage in stages for device in devices}
        if not units:
            pending.update(targets)
            continue
        previous = (pending | targets) or previous
        pending.clear()
        previous_units = units
        required.update(
            StepRequest(stage, unit, device) for stage, device in previous for unit in units
        )
    # ‘예열 시간과 조리는요?’, ‘오븐 조리 시간과 전자레인지는요?’의 생략된 조건을 잇는다.
    pending.update((stage, device) for stage, _ in previous for device in listed_devices)
    required.update(
        StepRequest(stage, unit, device) for stage, device in pending for unit in previous_units
    )
    return required


def supports_food_steps(required: set[StepRequest], scoped: list[str]) -> bool:
    if not required:
        return True
    # ‘예열 없이 12분 조리’는 조리만 증명한다. 한 수치가 두 단계에 걸치면 쓰지 않는다.
    devices = {request.device for request in required if request.device}
    proven = set()
    for segment in scoped:
        label, _, value = segment.partition(":")
        # ‘오븐/전자레인지’처럼 항목명이 공통이면 값에 명시된 기기를 우선한다.
        mentioned = set(APPLIANCE.findall(value)) or set(APPLIANCE.findall(label))
        if devices and mentioned - devices:
            continue
        stages = {step_subject(label, value)}
        if stages & STORAGE_STEPS:
            stages.add("보관")
        for request in required:
            if (
                request.stage in stages
                and (not request.device or request.device in mentioned)
                and re.search(request.unit, value)
            ):
                proven.add(request)
    return required <= proven


def supports_measurements(query: str, scoped: list[str], measures: list[str]) -> bool:
    for role in re.findall(r"(쓰기|읽기)속도", query):
        # ‘읽기/쓰기 속도’처럼 칸 이름에 둘 다 있으면 실제 값에 적힌 동작을 따른다.
        other = "읽기" if role == "쓰기" else "쓰기"
        if not any(
            role in s
            and re.search(r"\d(?:[kmgt]?b(?:yte)?s|[kmgt]bps)", s)
            and (other not in s or role in s.partition(":")[2])
            for s in scoped
        ):
            return False
    if re.search(SIZE, query) and re.search(PACKAGED + "|" + FOLDED + "|" + UNFOLDED, query):
        if not linked(scoped, DISTANCE):
            return False
    if "개봉" in query:
        if not linked(scoped, r"개봉", *re.findall(r"냉장|냉동|실온", query)):
            return False
        # ‘2029년 12월 31일’의 일자는 ‘개봉 후 며칠’의 근거가 될 수 없다.
        if PERIOD in measures or re.search(r"며칠|얼마나", query):
            relative = [re.sub(r"\d{1,2}월\d{1,2}일", "", s) for s in scoped]
            if not linked(relative, PERIOD):
                return False
    for proof in measures:
        if not linked(scoped, proof):
            return False
    if DURATION in measures and "재생" in query:
        if not linked(scoped, r"재생|사용시간|지속시간", DURATION):
            return False
    if SHIPPING_DURATION in measures:
        shipping = [s for s in scoped if not re.search(WARRANTY + r"|교환|반품|환불", s)]
        if not linked(shipping, SHIPPING, SHIPPING_DURATION):
            return False
    if re.search(WARRANTY, query) and re.search(r"기간|몇개월|몇년|얼마나", query):
        if not linked(scoped, WARRANTY, PERIOD):
            return False
    if DEGREES in measures:
        # ‘세탁 방법’ 칸에도 다림질 온도가 섞인다. 수온은 세탁 구절에서만 찾는다.
        if re.search(WASHING, query):
            washing = [s for s in scoped if not re.search(r"다림|다리미|건조|표백", s)]
            if not linked(washing, WASHING_PROOF, DEGREES):
                return False
        if re.search(r"다림|다리미", query) and not linked(scoped, r"다림|다리미", DEGREES):
            return False
        for direction in (r"상하|위아래", r"좌우|양옆"):
            if re.search(direction, query) and not linked(scoped, direction, DEGREES):
                return False
        if DURATION not in measures and any(
            not linked(scoped, device, DEGREES) for device in APPLIANCE.findall(query)
        ):
            return False
    # 단위가 같은 입력, 출력, 소비전력은 서로 바꿔 쓸 수 없다.
    for role in re.findall(r"출력|소비전력", query):
        if not any(
            role in s
            and re.search(POWER, s)
            and not (role == "소비전력" and "출력" in s.split(":")[-1])
            for s in scoped
        ):
            return False
    if DISTANCE in measures:
        if re.search(r"줄어|수축", query) and not linked(scoped, r"줄어|수축", DISTANCE):
            return False
        for axis in re.findall(r"가로|너비|세로|높이|지름|깊이|두께", query):
            wanted = r"가로|너비|폭|입구지름" if axis in ("가로", "너비") else axis
            if not any(
                re.search(DISTANCE, s) and (re.search(wanted, s) or re.search(r"\d[×x]\d", s))
                for s in scoped
            ):
                return False
    return True


def supports_ratio(question: str, scoped: list[str]) -> bool:
    # 비율이 있어도 질문한 성분의 비율이어야 한다.
    text = unicodedata.normalize("NFKC", question).casefold()
    component = re.search(
        r"([가-힣a-z0-9]+?)(?:의|이|가|은|는)?\s*(?:비율|비중|함량|함유량|함유율|몇\s*(?:%|퍼센트|프로))",
        text,
    ) or re.search(
        r"몇\s*(?:%|퍼센트|프로)(?:가|는)?\s*([가-힣a-z0-9]+?)(?:인가|예요|이에요|죠|[? ]|$)", text
    )
    if not component or component[1] in {"소재", "성분", "혼합", "섬유", "원단"}:
        return True
    name = compact(component[1])
    if name in {"울", "양모"}:
        return linked(scoped, r"울|양모", RATIO)
    if name == "면":
        return linked(scoped, r"(?<![겉앞뒷단표])면", RATIO)
    return linked(scoped, name, RATIO)


def evidence_rows(
    question: str, selected: dict[int, tuple[str, str]], product_name: str
) -> list[int]:
    question = re.sub(r"뚜껑(?:을)?\s*(?:딴\s*(?:다음|담|후)|따고)", "개봉 후", question)
    name = re.sub(
        r"[\s-]+(?:[a-zA-Z]+\d[\w-]*|블랙|화이트|그레이|레드|베이지|네이비|블루|그린|핑크)$",
        "",
        product_name,
    )
    # 기기 자체의 규격을 물을 때는 그 기기를 쓸 수 있는지 묻는 질문과 구분한다.
    for device in set(APPLIANCE.findall(compact(question))):
        if names_product(device, compact(name)):
            question = re.sub(
                rf"{device}(?:의|은|는)?\s*(?=(?:정격\s*)?(?:전압|소비전력|모델명|소음|무게|용량))",
                "제품 ",
                question,
            )
    parts = requested_parts(question, compact(name))
    query = compact(question)
    if parts and len(selected) > 1 and re.search(ASKS_MASS, query):
        # 부품의 무게를 물을 때 모델이 덧붙인 완제품 무게는 빼고 나머지 근거를 검증한다.
        selected = {
            i: (label, value)
            for i, (label, value) in selected.items()
            if not re.search(MASS, compact(value))
            or any(part in compact(label + value) for part in parts)
        }
    if not supported(question, list(selected.values()), parts):
        return []
    # 다른 사양을 덧붙인 경우에만 줄인다. 한 행이든 남은 묶음이든 같은 기준으로 검증한다.
    if len(selected) > 1:
        for i, (label, value) in list(selected.items()):
            if compact(label) in query or not separate_spec(label, value):
                continue
            if supported(question, [(label, value)], parts):
                continue
            other = [fact for j, fact in selected.items() if j != i]
            if supported(question, other, parts):
                del selected[i]
    return list(selected)


def separate_spec(label: str, value: str) -> bool:
    # 주의사항은 다른 근거를 한정할 수 있어 무관한 독립 사양으로 보지 않는다.
    field = compact(label)
    if field == "상품설명":
        if re.match(r"건조기(?:는|를|에)", compact(value)) and not re.search(
            WASHING_PROOF, compact(value)
        ):
            return True
        if not re.search(
            r"주의|권장|금지|제외|다만|때만|하지마|안돼|불가|없(?!이)|않", compact(value)
        ):
            return True
        field = compact(value).partition(":")[0]
    return bool(
        AMOUNT.search(compact(value))
        or APPLIANCE.fullmatch(field)
        or re.fullmatch(
            r"판매가|모델명|제조국|제조자|원산지|수입신고|색상|품종|등급|핏|식품유형|수량|품질보증기준",
            field,
        )
    )


def supported(question: str, selected: list[tuple[str, str]], parts: set[str]) -> bool:
    query = compact(question)
    if OUT_OF_SCOPE.search(query) or INSTRUCTION.search(query):
        return False
    if any(INSTRUCTION.search(compact(text)) for row in selected for text in row):
        return False
    # 상품명이나 ‘문의하세요’ 문구는 사양이 아니다.
    if not re.search(NAME, query):
        selected = [(label, value) for label, value in selected if label != "상품명"]
    if not selected or any(UNSPECIFIED.search(compact(v)) for _, v in selected):
        return False
    segments = clauses(selected)
    evidence = "\n".join(segments)
    direct = set(EXPLICIT.findall(query))
    if re.search(r"얼려|얼리", evidence) and re.search(DEGREES, evidence):
        direct.discard("냉동")
    if any(term not in evidence for term in parts | direct):
        return False
    steps = requested_steps(question)
    appliances = set(APPLIANCE.findall(query))
    for device in appliances - {request.device for request in steps}:
        if re.search(r"몇분|몇초|(?:조리|예열|가열|해동)시간", query):
            if not linked(segments, device, DURATION):
                return False
            continue
        if not any(
            device in s and USAGE.search(s) and all(part in s for part in parts) for s in segments
        ):
            return False

    # ‘충전 후 몇 시간 써요’는 사용 시간 칸에 충전이라는 말이 없어도 된다.
    running = RUN_TIME.search(query)
    matches = [
        proof
        for requested, proof in TOPICS
        if not (running and requested == CHARGING) and re.search(requested, query)
    ]
    if any(not re.search(proof, evidence) for proof in matches):
        return False
    for proof in (MATERIAL_PROOF, DETACH):
        if proof in matches and any(not linked(segments, part, proof) for part in parts):
            return False

    if DELIVERY_FEE in matches:
        region = re.search(r"([가-힣]{2,4})(?:도|까지|로|은|는)배송비", query)
        if region and region[1] not in evidence:
            return False
    measures = measurements(query, parts)
    scoped = measurement_scope(query, parts, segments)
    if PRICE.search(query) or "얼마" in query:
        for item in re.findall(
            r"([가-힣a-z0-9]{2,}?)(?:까지|도|을|를)?\s*(?:추가[한하했시해]|더한|합친)",
            question.casefold(),
        ):
            scoped = [s for s in scoped if compact(item) in s]
    if parts and re.search(SIZE, query) and not linked(scoped, DISTANCE + "|" + SIZE):
        return False
    if re.search(r"하중|지탱|적재", query):
        if not linked(scoped, r"하중|적재|지탱", MASS):
            return False
        if re.search(r"(?<!몸)무게|중량", query) and not any(
            re.search(MASS, s) and not re.search(r"하중|지탱|적재", s) for s in scoped
        ):
            return False
    if re.search(r"여분.*(?:색|컬러)", query) and not linked(segments, "여분", r"색|컬러"):
        return False
    if re.search(r"비용|요금", query):
        for service in re.findall(r"드라이클리닝|세탁소|설치|수선|포장", query):
            if not linked(segments, service, r"비용|요금|무료"):
                return False
    if RATIO in measures and not supports_ratio(question, scoped):
        return False
    if not all(
        supports_food_steps(steps, group) and supports_measurements(query, group, measures)
        for group in condition_groups(query, scoped)
    ):
        return False

    if not supports_accessories(query, question, segments, parts):
        return False

    return bool(
        appliances
        or direct
        or matches
        or measures
        or parts
        or INCLUDED.search(query)
        or any(compact(label) in query for label, _ in selected if label != "상품 설명")
        or shared_term(question, evidence)
    )


def supports_accessories(query: str, question: str, segments: list[str], parts: set[str]) -> bool:
    evidence = "\n".join(segments)
    for noun in re.findall(
        r"([가-힣a-z0-9]{2,}?)(?:가|이|도)\s*(?:있(?:나|어|죠|습)|들어간)",
        question.casefold(),
    ):
        if (
            noun
            not in {
                "선택지",
                "옵션",
                "내용",
                "정보",
                "종류",
                "안내",
                "제품",
                "상품",
                "사이즈",
            }
            and compact(noun) != "배송비"
            and compact(noun) not in evidence
        ):
            return False
    if "들어있" in query and (
        re.search(r"몇(?:k?g|그램|%|퍼센트|프로)", query) or re.search(ASKS_VOLUME, query)
    ):
        return True  # 함량과 무게, 용량은 이미 단위와 수치를 함께 검증했다.
    if INCLUDED.search(query) and not re.search(PACKAGED, query):
        if not linked(segments, INCLUSION) or any(
            not linked(segments, part, INCLUSION) for part in parts
        ):
            return False
    # 부품명은 동봉·분리 안내의 대상과 맞아야 한다.
    if not (INCLUDED.search(query) or "분리" in query):
        return True
    for item in re.findall(
        r"([가-힣a-z0-9]{2,}?)(?:도|두|까지|을|를)(?=\s*(?:같이|함께|딸려|포함|기본|제공|동봉|들어|오나요|분리))",
        question.casefold(),
    ):
        if item not in {"도구", "제품", "상품"} and not linked(
            segments, compact(item), INCLUSION if INCLUDED.search(query) else DETACH
        ):
            return False

    return True
