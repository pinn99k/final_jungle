from functools import cmp_to_key

from app.host.compat import Obj, at, collate, either, maybe, nth, rx, sub, text

# 방송 중에 일이 생겼을 때 하는 말. 글은 미리 써 두고 숫자만 채운다. AI를 부르지 않아 바로 말할 수 있다.
# 말은 모두 임시다. 승인한 대본(stories)에 같은 event가 있으면 그 말을 쓴다.
EVENTS = Obj(
    SOLD_OUT=Obj(
        say=[
            "어, {상품}이 방금 다 나갔어요!",
            "잠깐만요, {상품}은 지금 마지막 하나까지 나갔어요.",
            "아, {상품} 다 나갔다! 데려가신 분들 축하해요.",
            "방금 {상품}이 다 팔렸어요. 이건 이제 주문이 안 돼요.",
            "여기서 알려 드릴게요. {상품}은 남은 게 없어요.",
        ]
    ),
    SALE_ON=Obj(
        say=[
            "잠깐만요, {상품} 특별 할인이 막 시작됐어요! {전 값}에서 {값}이에요.",
            "어, 지금부터 {상품} 특별 할인이에요. {전 값}이던 게 {값}이요!",
            "말 끊고 이것부터요. {상품}이 지금 특별 할인해서 {값}이에요. 원래 {전 값}이고요.",
        ]
    ),
    # 할인하는 동안 중간에 들어온 손님도 알게 다시 알린다.
    SALE_STILL=Obj(
        say=[
            "{상품}은 지금 특별 할인 중이에요. {전 값}에서 {값}이요!",
            "막 오신 분들, {상품}이 지금 특별 할인 중이라 {값}이에요. 원래 {전 값}이고요.",
            "{상품} 특별 할인, 아직 하고 있어요. 지금 {값}이에요.",
            "{상품} 특별 할인은 {끝}까지예요. 지금은 {값}이고요.",
        ]
    ),
    SALE_OFF=Obj(
        say=[
            "{상품} 할인은 방금 끝났어요. 이제 {값}이에요.",
            "알려 드릴게요, {상품} 값이 다시 {값}으로 돌아왔어요.",
            "할인 시간이 다 됐네요. {상품}은 지금부터 {값}이에요.",
        ]
    ),
    # 남은 수를 숫자로 말하지 않는다. 목소리가 화면보다 늦어서, 들릴 때는 벌써 다 나갔을 수 있다.
    # {남음}은 "거의 다 나갔어요"나 "얼마 안 남았어요"다. 어느 쪽인지는 처음 수량에 견줘 core의 scant가 정한다.
    LOW_STOCK=Obj(
        say=[
            "잠깐만요, {상품}은 이제 {남음}. 남은 수는 화면에서 봐 주세요.",
            "어, {상품}은 {남음}! 몇 개인지는 화면에 떠 있어요.",
            "하나만 알려 드릴게요. {상품}은 {남음}. 남은 수는 화면에 있어요.",
            "아, {상품} 고민하던 분들! 이제 {남음}. 화면에서 남은 수 봐 주세요.",
        ]
    ),
    ORDER_RUSH=Obj(
        say=[
            "와, 방금 1분 사이에 주문이 {주문 수}개 들어왔어요!",
            "주문이 줄줄이 들어오네요. 1분 동안 {주문 수}개요!",
            "어어, 지금 주문이 몰려요. 방금 {주문 수}개 나갔어요.",
            "잠깐 자랑할게요. 1분 만에 {주문 수}개 나갔어요!",
            "주문 소리가 안 멈추네요. 방금만 {주문 수}개예요.",
        ]
    ),
    MANY_SOLD=Obj(
        say=[
            "오늘 방송에서 벌써 {주문 수}개가 나갔어요. 고마워요!",
            "지금까지 {주문 수}개 팔렸어요. 저 지금 신났어요.",
            "방금 {주문 수}개째 주문이 들어왔어요!",
        ]
    ),
    ORDER=Obj(
        say=[
            "어, 방금 {상품} 하나 나갔어요!",
            "오, {상품} 주문 들어왔다! 고마워요.",
            "방금 {상품} 데려가신 분, 고마워요!",
            "주문 왔어요! {상품}이네요.",
            "아, 지금 {상품} 하나 팔렸어요.",
        ]
    ),
    VIEWERS_UP=Obj(
        say=[
            "어, 새로 오신 분들 반가워요! 지금 {상품} 보고 있어요.",
            "방금 {시청자 수}명이 들어오셨네요. 어서 와요! 지금은 {상품} 이야기 중이에요.",
            "새로 오신 분들, 잘 왔어요. 지금 화면에 있는 게 {상품}이에요.",
            "사람이 늘었네요, 반가워요! 이건 {상품}이고 {값}이에요.",
            "막 들어오신 분들을 위해 다시 말할게요. 이건 {상품}, {값}이에요.",
        ]
    ),
)


# 욕설과 도배를 보고 흠칫 놀라는 말. 욕을 옮기거나 쓴 사람을 부르지 않는다. 부르면 다음 사람이 불리려고 또 쓴다.
# 할 때마다 놀라면 그것이 놀이가 되니, 한 번 놀란 뒤 얼마 동안은 조용히 가리기만 한다(core의 N.flinch).
FLINCH = Obj(
    욕설=[
        "어…! 깜짝이야. 방금 건 못 본 걸로 할게요.",
        "헉, 방금 건 좀 놀랐어요. 우리 고운 말로 놀아요.",
        "어우, 깜짝이야! 그런 말은 얼른 넘길게요.",
    ],
    도배=[
        "어어, 깜짝이야! 같은 글이 막 올라오네요. 한 번만 써도 보여요.",
        "우와, 채팅창이 확 밀려 올라가서 놀랐어요. 천천히 써 줘도 돼요.",
        "어, 똑같은 글이 줄줄이 와서 깜짝 놀랐어요. 한 번이면 돼요!",
    ],
)


# 관리봇이 인사에 받을 말을 안 써 왔을 때 쓰는 말.
HELLO = [
    "어서 와요! 편하게 보다 가요.",
    "왔어요? 잘 왔어요!",
    "반가워요! 자리 잡고 앉아요.",
    "어서 와요, 마침 이야기하던 참이에요.",
]


# 급한 일로 하던 말을 끊을 때 먼저 하는 말.
OOPS = ["엇, 잠시만요!", "앗, 잠깐만요!", "어, 잠시만요!"]


# 보여 주던 상품이 다 나간 뒤 다음 상품으로 넘어가는 말. 다시 들어온다고도, 다른 데서 사라고도 하지 않는다.
NEXT = [
    "찾던 분들께는 이제 {다음 상품} 보여 드릴게요.",
    "아쉬운 분들, 이번엔 {다음 상품} 같이 봐요.",
    "늦으신 분들 아쉽죠. 저랑 {다음 상품} 한번 봐요.",
]


# 오늘 파는 것이 모두 나갔을 때.
ALL_GONE = "이걸로 오늘 준비한 건 다 나갔어요! 함께해 준 분들 고마워요."


# 주문이 몰려 재고가 줄었을 때 두 소식을 묶은 말.
RUSH_LOW = [
    "주문이 몰려서 {상품}은 이제 {남음}. 남은 수는 화면에서 봐 주세요.",
    "주문이 계속 들어와서 {상품}은 {남음}! 몇 개인지는 화면에 떠 있어요.",
]


# 일이 겹쳤을 때의 차례와 말하는 때. 앞은 지금 말하는 상품일 때, 뒤는 다른 상품일 때다.
# 바로: 말하다가 끊는다. 문장: 하던 문장이 끝나면. 이야기: 한 이야기가 끝나면.
# 3은 정말 위험한 글이다. 채팅이라 여기 없고, core의 돌봄이 하던 문장 뒤에 받는다.
RANKS = Obj(
    SOLD_OUT=[[1, "바로"], [6, "이야기"]],
    SALE_ON=[[2, "바로"], [6.1, "이야기"]],
    SALE_OFF=[[2, "바로"], [6.1, "이야기"]],
    LOW_STOCK=[[4, "문장"], [6.2, "이야기"]],
    ORDER_RUSH=[[5, "문장"]],
    SALE_STILL=[[6.3, "이야기"]],
    MANY_SOLD=[[7, "이야기"]],
    VIEWERS_UP=[[7.1, "이야기"]],
    ORDER=[[8, "이야기"]],
)


def rank(e: Obj, talking: dict) -> list:
    return either(
        nth(RANKS[e.event], 0 if not e.product or e.product in talking else 1),
        at(RANKS[e.event], 0),
    )


# 겹친 일에서 지금 말할 것을 하나 고르고, 함께 말할 것을 묶고, 말할 까닭이 없어진 것을 버린다.
# @param list [{event, key, t, product, size, left, all: 상품이 통째로 다 나갔는지}]  @param talking 지금 말하는 상품 이름들
def settle(list_: list, talking: dict) -> Obj | None:
    def stock(e: Obj) -> bool:
        return e.event in ("SOLD_OUT", "LOW_STOCK")

    def gone(p: str) -> bool:
        return any(x.all and x.product == p for x in list_)

    def keep(e: Obj) -> bool:
        if e.all:
            return True
        if e.event == "ORDER":
            return not any(
                x.event == "ORDER_RUSH" or stock(x) and x.product == e.product for x in list_
            )
        return not e.product or not gone(e.product)

    alive = [x for x in list_ if keep(x)]

    def order(e: Obj) -> float:
        return at(rank(e, talking), 0)

    # 차례가 같으면 적게 남은 것, 나중에 온 것이 먼저다. 그것도 같으면 이름 차례라 늘 같은 답이 나온다.
    alive.sort(
        key=cmp_to_key(
            lambda a, b: (
                order(a) - order(b)
                or (a.left if a.left is not None else 0) - (b.left if b.left is not None else 0)
                or b.t - a.t
                or collate(a.key, b.key)
            )
        )
    )
    lead = at(alive, 0)
    if not lead:
        return None
    mates = [e for e in alive if e != lead and lead.product and e.product == lead.product]

    def of(name: str) -> list:
        return [e for e in mates if e.event == name]

    rush = next((e for e in alive if e.event == "ORDER_RUSH"), None)
    sale = next((e for e in mates if e.event.startswith("SALE")), None)
    told = [lead]
    if lead.event == "SOLD_OUT":
        told.extend(of("SOLD_OUT"))
    # 덧붙이는 소식은 하나다. 값이 먼저, 그다음이 남은 수다.
    if sale:
        told.append(sale)
    else:
        told.extend(of("LOW_STOCK")[:2])
    if lead.event == "LOW_STOCK" and rush:
        told.append(rush)
    return Obj(lead=lead, told=told, alive=alive, how=at(rank(lead, talking), 1))


# 일을 알린 뒤 하던 이야기로 돌아오는 말.
RETURN = Obj(
    상품=[
        "아까 {상품} 이야기하다 말았죠?",
        "자, 하던 {상품} 이야기 마저 할게요.",
        "어디까지 했더라. 아, {상품} 이야기요.",
        "그럼 다시 {상품} 이야기로 갈게요.",
    ],
    썰=[
        "아까 그 이야기 마저 하면요,",
        "어디까지 했더라. 아, 그 이야기요.",
        "참, 하던 이야기 끝은 들려드려야죠.",
    ],
    손님=["{손님}님, 아까 하던 말 마저 할게요.", "다시 {손님}님 이야기요."],
    답=["아까 답하던 거 마저 할게요.", "하던 답부터 마저 할게요."],
)


# 쉬는 동안의 몸짓. 진행자 화면이 이 이름을 받아 그림을 고른다.
POSES = ["끄덕임", "웃음", "상품 보기", "채팅 읽기", "생각하기"]


def batchim(w: str) -> bool:
    c = either(maybe(at(w.strip(), -1), lambda v: ord(v[0])), 0)
    if c >= 48 and c <= 57:
        return at(w.strip(), -1) in "013678"
    if rx(r"[A-Za-z]$").test(w):
        return rx(r"[lmnr]$", "i").test(w)  # L은 "엘", M은 "엠"으로 읽는다
    return c >= 0xAC00 and c <= 0xD7A3 and (c - 0xAC00) % 28 > 0


PAIRS = [
    ["은", "는"],
    ["이에요", "예요"],
    ["이네요", "네요"],
    ["이고", "고"],
    ["으로", "로"],
    ["이", "가"],
    ["을", "를"],
]


# 빈칸을 채우고 조사를 맞춘다. 채울 값이 없는 칸이 있으면 null.
def fill(text_: str, values_: Obj) -> str | None:
    ok = True

    def swap(_: str, k: str, j: str | None = None) -> str:
        nonlocal ok
        if j is None:
            j = ""
        v = values_[k]
        if v is None or v is None or v == "":
            ok = False
            return ""
        pair = next((x for x in PAIRS if j in x), None)
        return f"{text(v)}{nth(pair, 0 if batchim(v) else 1) if pair is not None else j}"

    out = sub(
        text_,
        rx(
            r"\{([^}]+)\}(이에요|예요|이네요|네요|이고|고(?= )|으로|로(?= )|은|는|이|가|을|를)?(?=[\s,.!?]|$|[가-힣])",
            "g",
        ),
        swap,
    )
    return out if ok else None
