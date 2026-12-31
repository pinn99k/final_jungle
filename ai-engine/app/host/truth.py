from typing import TYPE_CHECKING

from app.host.compat import (
    Obj,
    at,
    dumps,
    either,
    entries,
    get,
    match,
    match_all,
    maybe,
    number,
    orelse,
    rx,
    split,
    sub,
    text,
    truthy,
)

if TYPE_CHECKING:
    from app.host.core import Show

# 일어난 일을 말할 때, 그 일이 정말 방송 기록에 있는지 본다. 지시문으로 부탁하는 것만으로는 없던 주문을 말하는 일이 남았다.
COUNT = Obj(한=1, 하나=1, 두=2, 둘=2, 세=3, 셋=3, 네=4, 넷=4, 다섯=5, 여러=3, 많은=3)


def num(x: str) -> int:
    return COUNT[x] if COUNT[x] is not None else number(x)


SOLD = rx(
    r"나갔(다(?!가| ?오| ?와| ?들)|어요|네요|습니다)|팔렸|팔려 ?나|먼저 가져(가|갔)|(한|두|세|네|다섯|여러|많은|\d+) ?(분|명)(이|도)? ?[^.!?]{0,12}(샀|사셨|주문하셨|가져가셨)"
)
MANY = rx(
    r"(한|두|세|네|다섯|여러|많은|\d+|하나|둘|셋|넷) ?(개|벌|장|분|명)?(이|가|도|씩)? ?[^.!?]{0,6}(나갔|팔렸|팔려|가져가|샀|사셨|주문하셨)"
)
GONE = rx(r"(?<!거의 )다 (나갔|팔렸)|품절(이에요|됐|이라|입니다)|매진(이에요|됐|이라|입니다)")
OUT = rx(r"(?<!거의 )다 (나갔|나간|팔렸|팔린)|품절|매진|남은 (게|것이) 없")
NEARLY = rx(r"거의 다 (나갔|나간|팔렸|팔린)")
SCANT = rx(r"얼마 (안 남|없)|몇 (개|벌|장) (안 남|없)")
# 사라고 하거나 지금 파는 값으로 말하는 모양.
SELL = rx(
    r"구매|주문하|고르(세요|시면)|누르|담아|추천|가세요|사세요|\d원(이에요|이요|이고|이라|인데)"
)
AGAIN = rx(r"또 오셨|또 왔네|다시 오셨|다시 왔네|지난번에도|전에(도)? (와|오)|단골")
NOT = rx(r"않|안 |없|아니|몰라|모르|못 |말고|마세요")
# 사이즈 하나를 찍어 주는 말: "L이요", "M 고르세요", "XL로 가요".
PICK = rx(
    r"(?<![A-Za-z])(XXL|XL|L|M|S)(이|가|로|이면|면)? ?(요|예요|이에요|고르|사세요|사요|하세요|하시|해요|가세요|가요|돼요|되세요|알맞|맞아|맞을|딱)"
)
# 잘못 쓰면 다치거나 상품이 망가지는 쓰임. 상품 자료에 적혀 있을 때만 된다고 한다.
RISKY = [
    [rx(r"튀(기|긴|길|김|겨)"), rx(r"튀(기|긴|길|김|겨)")],
    [rx(r"전자레인지"), rx(r"전자레인지")],
    [rx(r"직화"), rx(r"직화")],
    [rx(r"오븐"), rx(r"오븐")],
    [rx(r"식기세척기"), rx(r"식기세척기")],
    [rx(r"건조기"), rx(r"건조기")],
    [rx(r"다림질|다리미"), rx(r"다림질|다리미")],
]
# 썰에서 있었던 일이나 아는 사람 이야기로 지어낸 말. 있을 법한 장면이라고 밝힌 이야기만 된다.
MADEUP = rx(
    r"(제|저희|내) ?(친구|언니|오빠|동생|엄마|아빠|남편|아내|가족|집)|아는 ?(언니|오빠|형|동생|분|사람|친구|지인)|지인(이|은|분)|(지난번|저번|예전|어제) ?(방송|손님)|(어떤|어느|한) ?(손님|고객)|실제로 있었|진짜 있었던|실화"
)
# 상품의 크기나 무게로 들리는 숫자. 장면 속이라도 자료에 있는 것만 말한다.
MEASURE = rx(
    r"(\d[\d,.]*) ?(kg|킬로|g|그램|cm|센티|mm|L|리터|ml|%|퍼센트|도|인분|개월|년)(?![가-힣]*(전|째))",
    "g",
)
SPOKEN = rx(
    r"(?<![가-힣])(한|두|세|네|다섯|여섯|일곱|여덟|아홉|열|스무|서른|삼|오|십) ?(킬로|리터|센티|인분)"
)
SIZE = rx(r"(?<![A-Za-z])(XXL|XL|L|M|S)(?![A-Za-z])", "g")
# 근거가 없으면 손님을 속이게 되는 낱말. 상품 자료에 있을 때만 쓴다.
CLAIMS = [
    "최저가",
    "1위",
    "특허",
    "무료 배송",
    "무료배송",
    "사은품",
    "품질 보증",
    "인증받",
    "정품 보장",
]


# 기록과 다른 까닭을 모두 돌려준다. 없으면 빈 목록이다. @param x 한 칸  @param show 방송  @param b 이번 말
def untrue(x: str, show: "Show", b: Obj | None = None) -> list:
    if b is None:
        b = Obj()
    s = show.s
    bad = []
    P = show.materials.product.products
    named = [p for p in P if any(w in x for w in show.nick(p))]
    sizes = either(match(x, SIZE), [])
    for y in split(x, rx(r"(?<=[.!?])\s+")):
        if (
            not SOLD.test(y)
            or GONE.test(y)
            or NEARLY.test(y)
            or rx(r"나갔(으면|다면|을)|[?？]").test(y)
        ):
            continue
        # 썰 속에서 사람이 문을 나간 것은 상품이 팔린 것이 아니다.
        if b.do == "썰" and not named and not rx(r"팔|주문|샀|사셨|개|벌").test(y):
            continue
        size_ = either(match(y, SIZE), [])
        own = [p for p in P if any(w in y for w in show.nick(p))]
        now = [o for o in s.orders if s.now - o.t < 90]

        def fits(o: Obj) -> bool:
            return (not own or show.prod(o.product) in own) and (
                not size_ or not o.size or o.size in size_
            )

        many = num(
            orelse(
                maybe(match(y, MANY), lambda v: at(v, 1)),
                lambda: "두" if rx(r"잇달아|연달아|연속|줄줄이").test(y) else "한",
            )
        )
        if rx(r"(안|못) ?(나갔|팔렸)").test(y):
            continue
        if rx(r"오늘|지금까지|벌써").test(y) and len([x for x in s.orders if fits(x)]) >= many:
            continue
        if not now:
            bad.append("방금 팔린 것이 없다. 나갔다거나 누가 샀다고 말하지 않는다")
        elif len([x for x in now if fits(x)]) < many or any(
            not any(show.prod(o.product) == p for o in now) for p in own
        ):
            bad.append(
                f"방금 팔린 것은 {show.sold()}뿐이다. 팔리지 않은 상품이나 사이즈, 더 많은 수를 말하지 않는다"
            )
    # 냄비를 산다고 적고 화면에 뜬 프라이팬을 누르는 손님이 있다. 산 것은 글이 아니라 주문 기록으로 말한다.
    buyer = next((t for t in s.topics if t.id == b.topic and t.glad), None)
    has = [x for x in [s.had[n] for n in either(get(buyer, "names"), [])] if x]
    if (
        has
        and len(has) == len(buyer.names)
        and named
        and not b.also
        and not any(show.short[p.name] in has for p in named)
    ):
        bad.append(f"이 손님이 산 것은 {', '.join(has)}이다. 다른 상품을 산 것처럼 말하지 않는다")
    stock = [
        x
        for x in entries(s.stock)
        if (not named or any((x[0]).startswith(f"{p.name}|") for p in named))
        and (
            not sizes
            or any((x[0]).endswith(f"|{z}") for z in sizes)
            or not rx(r"\|(XXL|XL|L|M|S)$").test(x[0])
        )
    ]
    # 다 나간 상품은 물었을 때만 다 나갔다고 말한다. 설명하거나 권하면 못 사는 것을 파는 방송이 된다.
    if not OUT.test(x):
        for p in [p for p in P if show.sold_out(p) and show.names(x, p)]:
            if b.kind in ("상품", "안내", "끝인사") or SELL.test(x):
                bad.append(
                    f"{show.short[p.name]}은(는) 다 나갔다. 설명하거나 사라고 하지 않고 남은 상품을 말한다"
                )
        if (
            len(named) == 1
            and len(sizes) == 1
            and not show.sold_out(at(named, 0))
            and s.stock[f"{at(named, 0).name}|{at(sizes, 0)}"] == 0
            and (SELL.test(x) or PICK.test(x))
        ):
            bad.append(f"{at(named, 0).name} {at(sizes, 0)}은(는) 다 나갔다. 권하지 않는다")
    if GONE.test(x) and not any(n == 0 for _, n in stock):
        bad.append("아직 남아 있다. 다 나갔다고 말하지 않는다")
    # 거의 다 나갔다는 말은 처음 수량에 견줘 정말 그럴 때만 한다. 이름을 안 대면 화면의 상품 이야기로 듣는다.
    # "구스 XL이요? 두 개 남았어요."처럼 물음을 되받은 뒤에 하는 말도 본다.
    flat_ = " ".join([y for y in split(x, rx(r"(?<=[.!?？])\s+")) if not rx(r"[?？]").test(y)])
    if b.do != "썰" and (NEARLY.test(flat_) or named and SCANT.test(flat_)):
        now = named if named else [show.prod(either(get(s.shown, "name"), s.product))]
        real = [
            y
            for p in [x for x in now if x]
            for y in [show.scant(show.stock_of(p.name, z)) for z in (sizes if sizes else [None])]
        ]
        if not real or any(not w or NEARLY.test(flat_) and not rx(r"거의").test(w) for w in real):
            bad.append(
                f"거의 다 나간 것이 아니다. [남은 것]은 {show.left()}이다. 거기 적힌 만큼만 말한다"
            )
    left = match(
        flat_, rx(r"(\d+|한|두|세|하나|둘|셋) ?(개|벌|장|병)?(만|밖에|뿐)? ?(안 )?남(았|아)")
    )
    asked = next((t for t in s.topics if t.id == b.topic), None)
    count = rx(r"남았|남은|남아|재고|몇 ?(개|벌)").test(either(get(asked, "label"), "")) and rx(
        r"(\d+|한|두|세|네|다섯) ?(개|벌|장|병)(예요|이에요|요|밖에|뿐| 있)"
    ).test(flat_)
    if count or left is not None and not (b.do == "썰" and not at(left, 2) and not named):
        bad.append(
            "남은 수를 숫자로 말하지 않는다. 목소리가 화면보다 늦다. [남은 것]에 적힌 말로 하고 남은 수는 화면에서 봐 달라고 한다"
        )
    up = (len(b.size) if b.size is not None else None) and match(
        x, rx(r"(\d+) ?(cm|센티)[^.!?]{0,8}(위|떠|뜨|올라)")
    )
    if truthy(up) and f" {at(up, 1)}cm 위" not in " ".join(b.size):
        bad.append(f"밑단은 바닥에서 {at(up, 1)}cm가 아니다. [셈해 둔 길이]의 숫자만 쓴다")
    if AGAIN.test(x):
        who = next((t for t in s.topics if t.id == b.topic), None)
        told = " ".join(
            [
                either(get(next((c for c in s.chats if c.id == id_), None), "text"), "")
                for id_ in either(orelse(get(who, "fresh"), lambda: get(who, "chats")), [])
            ]
        )
        if not (
            any(get(s.people[n], "past") for n in who.names) if who is not None else None
        ) and not rx(r"아까|저번|지난|또 ?왔|다시 ?(왔|옴)|산 사람|샀").test(told):
            bad.append("이 손님은 전에 온 기록이 없다. 다시 왔다고 말하지 않는다")
    if (
        show.late()
        and rx(r"오늘 (안에 |바로 |중으로 |중에 )?(나가|보내|출발|부쳐|발송)").test(x)
        and not NOT.test(x)
    ):
        bad.append("오늘 보내는 시각이 지났다. 지금 주문하면 다음 평일에 보낸다")
    # "불에 올리면 안 돼요"는 반품 이야기에서 빠져나와 쓰지 말라는 말로 들린다.
    topic = next((t for t in s.topics if t.id == b.topic), None)
    if rx(r"반품|교환|환불").test(either(get(topic, "label"), "")):
        for y in split(x, rx(r"(?<=[.!?])\s+")):
            if rx(r"안 (돼|되|됩)").test(y) and not rx(r"반품|교환|환불").test(y):
                bad.append(
                    f'"{y}"는 그 일을 하지 말라는 말로 들린다. 반품이 안 된다고 그 문장 안에 넣는다'
                )
    if b.kind == "끝인사" and rx(r"시작하자마자|켜자마자|(맨|제일) 처음에").test(x):
        bad.append("그 채팅이 언제 왔는지 틀리게 말할 수 있다. 때는 빼고 말한다")
    facts = dumps(
        [show.materials.product, show.materials.talk if show.materials.talk is not None else Obj()]
    )
    for w, own in RISKY:
        if w.test(x) and not own.test(facts) and not NOT.test(x) and not rx(r"[?？]").test(x):
            bad.append(
                f'"{at(match(x, w), 0)}"은 사실에 없는 쓰임이다. 권하거나 하는 법을 알려 주지 않고 되는지 모른다고 한다'
            )
    if rx(
        r"(이번?|오늘) ?방송[^.!?]{0,24}(할인|쿠폰)|(할인|쿠폰)[^.!?]{0,14}(안 할|없을 거|예정)"
    ).test(x) and NOT.test(x):
        bad.append(
            "앞으로 할인이 있을지는 모른다. 방송 내내 없을 것처럼 말하지 않고 지금은 없다고만 한다"
        )
    if any(
        PICK.test(y) and not rx(r"가슴|[?？]").test(y) for y in split(x, rx(r"(?<=[.!?])\s+"))
    ) and show.unsized(topic):
        bad.append(
            "이 손님이 평소 입는 사이즈를 모른다. 사이즈를 하나 찍지 않고 평소 사이즈를 적어 달라고 한다"
        )
    for w in CLAIMS:
        if w in x and w not in facts and not NOT.test(x):
            bad.append(f'"{w}"은 사실에 없는 자랑이다')
    if b.do == "썰":
        if MADEUP.test(x):
            bad.append(
                '있었던 일이나 아는 사람 이야기로 지어냈다. "이런 분 꼭 있죠"처럼 있을 법한 장면으로 말한다'
            )
        for _, n, *_ in match_all(x, rx(r"([가-힣A-Za-z0-9]{2,16})님", "g")):
            if not rx(
                r"(부모|어머|아버|장모|장인|선생|사장|고객|팀장|부장|과장|대표|이모|기사)$"
            ).test(n) and not any(c.name.endswith(n) for c in s.chats):
                bad.append(f"{n}님은 이 방송에 없는 손님이다")
        own = sub(facts, rx(r"[\s,]", "g"), "")
        for m, n, unit, *_ in match_all(x, MEASURE):
            same = either(Obj(킬로="kg", 그램="g", 센티="cm", 리터="L", 퍼센트="%")[unit], unit)
            num1 = sub(n, rx(r",", "g"), "")
            if not rx(f"(^|[^\\d.]){sub(num1, '.', '\\.')}({unit}|{same})").test(own):
                bad.append(f'"{m}"은 자료에 없는 숫자다. 장면 속이라도 상품의 크기나 무게로 들린다')
        if SPOKEN.test(x) and named:
            bad.append(f'"{text(at(match(x, SPOKEN), 0))}"은 자료의 숫자로 말하거나 뺀다')
    old = show.stale(x)
    if old:
        bad.append(old)
    return bad
