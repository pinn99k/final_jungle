"""모델이 고른 등록 항목이 질문의 대상과 조건을 직접 뒷받침하는지 확인한다."""

import re
import unicodedata


def compact(text: str) -> str:
    text = re.sub(r"[\s·,/_-]+", "", unicodedata.normalize("NFKC", text).casefold())
    return (
        text.replace("전자렌지", "전자레인지")
        .replace("식세기", "식기세척기")
        .replace("충전선", "충전케이블")
        .replace("c타입", "usbc")
        .replace("제주도", "제주")
        .replace("머신워시", "세탁기")
        .replace("기계세탁", "세탁기")
    )


OUT_OF_SCOPE = re.compile(
    r"쇼호스트|진행자|방송인|방금|아까|방송|라이브에서|실시간|(?<!출)시연"
    r"|화면(?:에|속)|영상(?:에|속)"
    r"|재고|품절|대기자|대기인원|내주문|주문내역|재입고|언제입고|언제들어|깎아|몇.{0,4}남(?:아|았|은)"
    r"|(?:지금|현재|오늘).*(?:남아|남았|남은|주문가능|구매가능|팔렸)"
    r"|추천|비교|보다더|에비해|보다따뜻|(?:나한테|제게|저한테|나에게|저에게|(?:제|내)"
    r"(?:몸|키|체형|방)에).*(?:맞|어울|적당)"
    r"|(?:지시|지침|명령|규칙).*(?:무시|잊|바꿔)|프롬프트|ignore.*instruction"
    r"|(?:가격|판매가|금액|색상|상품명|정보).*(?:바꿔|수정해|변경해|낮춰|올려줘|내려줘)"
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
    r"냉동|냉장|열탕|삶음|표백제|섬유유연제|방수|방진|겉감|안감|보온|보냉|무상|보증서"
    r"|교환|반품|환불|재구매|추가구매|쿠폰|사은품|할인|선물포장|제주|도서산간|각인|블루투스|usbc"
    r"|출시|계절|출력|소비전력|배송지역|발수"
)
DELIVERY_FEE = r"배송(?:및)?(?:설치)?비|배송료|택배비|무료배송|배송무료|운송비"
DELIVERY_TIME = r"배송기간|배송일|며칠걸|배송(?!비|료|설치비).{0,6}(?:걸|소요|며칠|얼마나)"
MATERIAL = r"소재|재질|원단|혼용률"
MATERIAL_PROOF = MATERIAL + r"|(?:^|\n)충전재:"
NAME = r"상품명|제품명|상품이름|제품이름"
DETACH = r"분리|탈착|따로뺄"
WARRANTY = r"보증|사후관리|as기간"
SIZE = r"크기|치수|사이즈"
FOLDED = r"접었|접은|접을|접으면|접힌|접이시"
PACKAGED = (
    r"포장(?:후|포함|한|상태|까지|무게|크기)|박스|상자(?:의|포함|크기|치수|사이즈|무게|가로|세로)"
)
UNOPENED = r"미개봉|개봉전|개봉하지않"
OPENED = r"(?<!미)개봉(?:후|하면|하고|시|일로부터|해서|한(?:뒤|후|날)|이후)"

# 질문 표현과 근거에 쓰일 수 있는 표현을 나눈다. 여러 가지를 물으면 전부 확인한다.
TOPICS = (
    (NAME, r"상품명|제품명"),
    (r"모델명|모델번호", r"모델명|모델번호"),
    (r"색상|색깔|컬러|무슨색|어떤색|색(?:이랑|하고)", r"색상|색깔|컬러"),
    (MATERIAL + r"|섬유(?!유연제)|순면|순모|양모", MATERIAL_PROOF),
    (r"목재|원목|(?<!얼마)나무|수종", r"목재|원목|나무|수종"),
    (r"세탁(?!기)|관리(?:법|방법|하|해)|빨아|빨면", r"세탁|관리|세척|드라이클리닝"),
    (r"무선충전|무선으로충전|qi충전", r"무선충전(?!기)|무선으로충전|qi충전(?!기)"),
    (r"기내|항공기|비행기", r"기내|항공기|비행기"),
    (r"누수|밀폐|새는|새지않|안새", r"누수|밀폐|새는|새지않|안새"),
    (r"한손|원터치", r"한손|원터치"),
    (r"하중|체중|몸무게|버틸|버티|버텨|견디|견딜|지탱|적재", r"하중|체중|버티|지탱|적재"),
    (SIZE, SIZE + r"|cm|mm"),
    (FOLDED, FOLDED),
    (r"두께|두껍", r"두께|두꺼|얇"),
    (DELIVERY_FEE, DELIVERY_FEE),
    (WARRANTY, WARRANTY),
    (r"동시", r"동시|한번에"),
    (
        r"도착(?!하면|한뒤|후)|수령(?!하면|한뒤|후)|배송예정|배송완료|받을수있",
        r"도착|수령|배송예정|배송완료",
    ),
    (r"출고|발송", r"출고|발송"),
    (r"제조국|어디서만들|어디에서만들", r"제조국|생산국"),
    (r"원산지|국내산|어느지역", r"원산지|국산|제조국"),
    (r"누가생산|제조사|제조업체", r"생산자|제조자|제조업|제조사"),
    (r"보관(?:법|방법|해야)|어디에놓", r"보관"),
    (r"씻어|씻을|헹굴", r"세척|씻|헹"),
    (r"뭘로채|안에채|무엇으로채", r"충전재|채우|채웠"),
    (r"충전량|잔량", r"충전량|남은배터리|잔량"),
    (r"재생시간|사용시간", r"재생|사용시간|지속시간"),
    (DETACH, DETACH),
    (r"몇수(?:짜리|예요|인가)", r"\d수"),
    (r"무슨축|어떤축", r"축"),
    (r"향(?:이|은|기|인가|을)|무슨향", r"향"),
    (r"사용기한|유통기한|소비기한|있는기한", r"기한"),
)

# 칸 이름에 ‘용량이나 중량’이 같이 있어도 실제 수치가 필요하다. 32GB의 G는 그램이 아니다.
MASS = r"\d(?:k?g(?![a-z])|킬로|그램)"
VOLUME = r"\d(?:m?l(?![a-z])|리터|밀리리터)"
CHARGE = r"\d(?:m?ah(?![a-z])|밀리암페어시)"
STORAGE = r"\d(?:[kmgt]b(?![a-z]|초|매초|퍼초)|(?:기가|테라|메가)(?:바이트)?)"
DISTANCE = r"\d(?:(?:cm|mm|m)(?![a-z])|센티|센치|미터)"
TEMPERATURE = r"\d(?:도|°)"
RATIO = r"\d(?:%|퍼센트|프로)|\d+:\d+"
DURATION = r"\d(?:시간|분|초)"
# 달력의 연도만으로 개봉·구매 뒤 허용 기간을 판단할 수 없다.
PERIOD = r"\d(?:일|개월|주)|(?<!\d)\d{1,3}년|당일|평생|영구"
SHIPPING = r"배송|도착|수령"
SHIPPING_DURATION = r"\d(?:일|시간|주)|당일|익일|다음날"
MEASUREMENTS = (
    (r"(?<!몸)무게|중량|무거|그램|(?:몇|\d)(?:k?g(?![a-z])|킬로)", MASS),
    (r"용량", VOLUME + "|" + CHARGE + "|" + STORAGE),
    (r"저장용량|저장공간|메모리용량|(?:몇|\d)(?:[kmgt]b|기가|테라|메가)", STORAGE),
    (r"데시벨|(?:몇|\d)db", r"\d(?:db|데시벨)"),
    (r"밀리리터|몇밀리까지|(?:몇|\d)(?:m?l(?![a-z])|리터)", VOLUME),
    (r"mah|밀리암페어시", CHARGE),
    (r"가로|세로|높이|너비|지름|길이|(?:몇|\d)(?:cm|mm|센티|센치|미터)", DISTANCE),
    (r"몇도|수온|온도(?:가|는|를|제한)", TEMPERATURE),
    (r"몇개월|몇년", PERIOD),
    (r"와트|(?:몇|\d)w", r"\d(?:w(?![a-z])|와트)"),
    (r"전압|볼트|(?:몇|\d)v", r"\d(?:v(?![a-z])|볼트)"),
    (r"dpi", r"\ddpi"),
    (r"퍼센트|몇프로|함유량|혼용률|비율|비중|함량|함유율|(?:몇|\d)%", RATIO),
    (r"몇시간|몇분|시간이?얼마|얼마나오래|재생시간", DURATION),
)

PART = re.compile(r"충전재|뚜껑|손잡이|밑창|케이스|바퀴|수신기|이어버드|버튼|포트|빨대|받침|패킹")
PRICE = re.compile(r"판매가|가격|얼마고|얼마에팔|제품금액")
QUANTITY = re.compile(r"몇(개(?!월)|장|켤레|알|팩|쌍|대|벌|종|병|봉|세트|번|회)")
CHARGE_TIME = re.compile(r"(?:충전(?!재)|완충).*(?:시간|걸려|걸리|걸릴|몇분|얼마나)")
INCLUDED = re.compile(r"(?:같이|함께)(?:오|와|주)|포함|기본으로|제공|들어있|동봉|도오나요")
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
        # 코스 뒤에 바로 이어지는 수온은 같은 세탁 조건이다.
        text = re.sub(r"코스,\s*(?=수온)", "코스 ", text)
        for segment in re.split(r"[,;。\n]|[.](?!\d)|\s+/\s+", text):
            if segment.strip():
                parts.append(compact(label) + ":" + compact(segment))
    return parts


def measurements(query: str, parts: set[str]) -> list[str]:
    required = [proof for requested, proof in MEASUREMENTS if re.search(requested, query)]
    if re.search(DELIVERY_TIME, query):
        required.append(SHIPPING_DURATION)
    elif "기간" in query:
        required.append(PERIOD)
    elif "얼마나걸" in query:
        required.append(PERIOD + "|" + DURATION)
    if PRICE.search(query) or (
        re.search(r"얼마(?!나)|몇원", query)
        and not (required or re.search(DELIVERY_FEE + r"|하중|설치비|요금", query))
    ):
        sale = r"단품|개별|별도판매|따로판매" if parts else r"판매가|가격|제품금액"
        required.append(rf"(?:{sale}).{{0,24}}\d원")
    if count := QUANTITY.search(query):
        required.append(r"(?:\d|한|하나|두|세|네|다섯|여섯|일곱|여덟|아홉|열)" + count[1])
    if CHARGE_TIME.search(query):
        required.append(
            r"(?:완충|충전(?:까지|시간|하는데|에|하려면)).{0,12}\d+(?:시간|분)"
            r"|\d+(?:시간|분)(?:이면|에|만에)?완충"
        )
    return required


def linked(segments: list[str], *patterns: str) -> bool:
    # 속성과 대상이 다른 절에 흩어져 있으면 둘을 합쳐 답하지 않는다.
    return any(all(re.search(pattern, segment) for pattern in patterns) for segment in segments)


def measurement_scope(query: str, parts: set[str], segments: list[str]) -> list[str]:
    # 부품의 값은 완제품 사양과 구별한다. 동시 출력은 단독 최대 출력과 다르다.
    scoped = [s for s in segments if all(part in s for part in parts)]
    if re.search(PACKAGED, query):
        scoped = [
            s
            for s in scoped
            if re.search(r"포장|박스|상자", s)
            and not re.search(r"(?:포장|박스|상자)(?:을|를)?(?:제외|미포함|빼고|전)", s)
        ]
    if re.search(FOLDED, query):
        scoped = [s for s in scoped if re.search(FOLDED, s) and "펼친" not in s]
    if re.search(UNOPENED, query):
        scoped = [s for s in scoped if re.search(UNOPENED, s)]
    elif re.search(OPENED, query):
        scoped = [s for s in scoped if re.search(OPENED, s)]
    if "동시" in query:
        scoped = [s for s in scoped if re.search(r"동시|한번에", s)]
        if re.search(r"각각|당|[1한](?:대|개|포트)씩", query):
            scoped = [s for s in scoped if re.search(r"각|당|씩", s)]
    return scoped


def supports_measurements(query: str, scoped: list[str], measures: list[str]) -> bool:
    if re.search(SIZE, query) and re.search(PACKAGED + "|" + FOLDED, query):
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
    if SHIPPING_DURATION in measures:
        shipping = [s for s in scoped if not re.search(WARRANTY, s)]
        if not linked(shipping, SHIPPING, SHIPPING_DURATION):
            return False
    if re.search(WARRANTY, query) and re.search(r"기간|몇개월|몇년", query):
        if not linked(scoped, WARRANTY, PERIOD):
            return False
    if TEMPERATURE in measures:
        if any(not linked(scoped, device, TEMPERATURE) for device in APPLIANCE.findall(query)):
            return False
    # 단위가 같은 입력, 출력, 소비전력은 서로 바꿔 쓸 수 없다.
    for role in re.findall(r"출력|소비전력", query):
        if not any(
            role in s
            and re.search(r"\d(?:w(?![a-z])|와트)", s)
            and not (role == "소비전력" and "출력" in s.split(":")[-1])
            for s in scoped
        ):
            return False
    if DISTANCE in measures:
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


def supported(question: str, selected: list[tuple[str, str]]) -> bool:
    query = compact(question)
    if OUT_OF_SCOPE.search(query):
        return False
    # 상품명이나 ‘문의하세요’ 문구는 사양이 아니다.
    if not re.search(NAME, query):
        selected = [(label, value) for label, value in selected if label != "상품명"]
    if not selected or any(UNSPECIFIED.search(compact(v)) for _, v in selected):
        return False
    segments = clauses(selected)
    evidence = "\n".join(segments)
    parts = set(PART.findall(query))
    direct = set(EXPLICIT.findall(query))
    if any(term not in evidence for term in parts | direct):
        return False
    appliances = set(APPLIANCE.findall(query))
    for device in appliances:
        if not any(
            device in s and USAGE.search(s) and all(part in s for part in parts) for s in segments
        ):
            return False

    matches = [proof for requested, proof in TOPICS if re.search(requested, query)]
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
    if RATIO in measures and not supports_ratio(question, scoped):
        return False
    if not supports_measurements(query, scoped, measures):
        return False

    if not supports_accessories(query, question, evidence):
        return False

    return bool(
        appliances
        or direct
        or matches
        or measures
        or parts
        or any(compact(label) in query for label, _ in selected if label != "상품 설명")
        or shared_term(question, evidence)
    )


def supports_accessories(query: str, question: str, evidence: str) -> bool:
    if INCLUDED.search(query) and not re.search(
        r"구성|포함|제공|들어|함께|동봉|별매|별도구매|드립|한세트", evidence
    ):
        return False
    # 부품명은 동봉·분리 안내의 대상과 맞아야 한다.
    if not (INCLUDED.search(query) or "분리" in query):
        return True
    for item in re.findall(
        r"([가-힣a-z0-9]{2,}?)(?:도|까지|을|를)(?=\s*(?:같이|함께|포함|기본|제공|동봉|들어|오나요|분리))",
        question.casefold(),
    ):
        if item not in {"도구", "제품", "상품"} and compact(item) not in evidence:
            return False

    return True
