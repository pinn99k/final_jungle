// 방송 중에 일이 생겼을 때 하는 말. 글은 미리 써 두고 숫자만 채운다. AI를 부르지 않아 바로 말할 수 있다.
// 말은 모두 임시다. 승인한 대본(stories)에 같은 event가 있으면 그 말을 쓴다.

export const EVENTS = {
  SOLD_OUT: {
    say: [
      "어, {상품}이 방금 다 나갔어요!",
      "잠깐만요, {상품}은 지금 마지막 하나까지 나갔어요.",
      "아, {상품} 다 나갔다! 데려가신 분들 축하해요.",
      "방금 {상품}이 다 팔렸어요. 이건 이제 주문이 안 돼요.",
      "여기서 알려 드릴게요. {상품}은 남은 게 없어요.",
    ],
  },
  SALE_ON: {
    say: [
      "잠깐만요, {상품} 특별 할인이 막 시작됐어요! {전 값}에서 {값}이에요.",
      "어, 지금부터 {상품} 특별 할인이에요. {전 값}이던 게 {값}이요!",
      "말 끊고 이것부터요. {상품}이 지금 특별 할인해서 {값}이에요. 원래 {전 값}이고요.",
    ],
  },
  // 할인하는 동안 중간에 들어온 손님도 알게 다시 알린다.
  SALE_STILL: {
    say: [
      "{상품}은 지금 특별 할인 중이에요. {전 값}에서 {값}이요!",
      "막 오신 분들, {상품}이 지금 특별 할인 중이라 {값}이에요. 원래 {전 값}이고요.",
      "{상품} 특별 할인, 아직 하고 있어요. 지금 {값}이에요.",
      "{상품} 특별 할인은 {끝}까지예요. 지금은 {값}이고요.",
    ],
  },
  SALE_OFF: {
    say: [
      "{상품} 할인은 방금 끝났어요. 이제 {값}이에요.",
      "알려 드릴게요, {상품} 값이 다시 {값}으로 돌아왔어요.",
      "할인 시간이 다 됐네요. {상품}은 지금부터 {값}이에요.",
    ],
  },
  LOW_STOCK: {
    say: [
      "잠깐만요, {상품}이 이제 {남은 수량}개 남았어요.",
      "어, {상품} 남은 게 {남은 수량}개예요. 보고 계셨으면 지금이에요.",
      "하나만 알려 드릴게요. {상품}은 {남은 수량}개 남았어요.",
      "{상품}이 많이 나갔네요. 지금 {남은 수량}개 있어요.",
      "아, {상품} 고민하던 분들! 이제 {남은 수량}개예요.",
    ],
  },
  ORDER_RUSH: {
    say: [
      "와, 방금 1분 사이에 주문이 {주문 수}개 들어왔어요!",
      "주문이 줄줄이 들어오네요. 1분 동안 {주문 수}개요!",
      "어어, 지금 주문이 몰려요. 방금 {주문 수}개 나갔어요.",
      "잠깐 자랑할게요. 1분 만에 {주문 수}개 나갔어요!",
      "주문 소리가 안 멈추네요. 방금만 {주문 수}개예요.",
    ],
  },
  MANY_SOLD: {
    say: [
      "오늘 방송에서 벌써 {주문 수}개가 나갔어요. 고마워요!",
      "지금까지 {주문 수}개 팔렸어요. 저 지금 신났어요.",
      "방금 {주문 수}개째 주문이 들어왔어요!",
    ],
  },
  ORDER: {
    say: [
      "어, 방금 {상품} 하나 나갔어요!",
      "오, {상품} 주문 들어왔다! 고마워요.",
      "방금 {상품} 데려가신 분, 고마워요!",
      "주문 왔어요! {상품}이네요.",
      "아, 지금 {상품} 하나 팔렸어요.",
    ],
  },
  VIEWERS_UP: {
    say: [
      "어, 새로 오신 분들 반가워요! 지금 {상품} 보고 있어요.",
      "방금 {시청자 수}명이 들어오셨네요. 어서 와요! 지금은 {상품} 이야기 중이에요.",
      "새로 오신 분들, 잘 왔어요. 지금 화면에 있는 게 {상품}이에요.",
      "사람이 늘었네요, 반가워요! 이건 {상품}이고 {값}이에요.",
      "막 들어오신 분들을 위해 다시 말할게요. 이건 {상품}, {값}이에요.",
    ],
  },
};
/** 급한 일로 하던 말을 끊을 때 먼저 하는 말. */
export const OOPS = ["엇, 잠시만요!", "앗, 잠깐만요!", "어, 잠시만요!"];
/** 보여 주던 상품이 다 나간 뒤 다음 상품으로 넘어가는 말. 다시 들어온다고도, 다른 데서 사라고도 하지 않는다. */
export const NEXT = [
  "찾던 분들께는 이제 {다음 상품} 보여 드릴게요.",
  "아쉬운 분들, 이번엔 {다음 상품} 같이 봐요.",
  "늦으신 분들 아쉽죠. 저랑 {다음 상품} 한번 봐요.",
];
/** 오늘 파는 것이 모두 나갔을 때. */
export const ALL_GONE =
  "이걸로 오늘 준비한 건 다 나갔어요! 함께해 준 분들 고마워요.";
/** 주문이 몰려 재고가 줄었을 때 두 소식을 묶은 말. */
export const RUSH_LOW = [
  "주문이 몰려서 {상품}은 이제 {남은 수량}개 남았어요.",
  "주문이 계속 들어와서 {상품}이 {남은 수량}개밖에 안 남았어요.",
];

/**
 * 일이 겹쳤을 때의 차례와 말하는 때. 앞은 지금 말하는 상품일 때, 뒤는 다른 상품일 때다.
 * 바로: 말하다가 끊는다. 문장: 하던 문장이 끝나면. 이야기: 한 이야기가 끝나면.
 * 3은 정말 위험한 글이다. 채팅이라 여기 없고, core의 돌봄이 하던 문장 뒤에 받는다.
 */
const RANKS = {
  SOLD_OUT: [
    [1, "바로"],
    [6, "이야기"],
  ],
  SALE_ON: [
    [2, "바로"],
    [6.1, "이야기"],
  ],
  SALE_OFF: [
    [2, "바로"],
    [6.1, "이야기"],
  ],
  LOW_STOCK: [
    [4, "문장"],
    [6.2, "이야기"],
  ],
  ORDER_RUSH: [[5, "문장"]],
  SALE_STILL: [[6.3, "이야기"]],
  MANY_SOLD: [[7, "이야기"]],
  VIEWERS_UP: [[7.1, "이야기"]],
  ORDER: [[8, "이야기"]],
};
export const rank = (e, talking) =>
  RANKS[e.event][!e.product || talking.has(e.product) ? 0 : 1] ??
  RANKS[e.event][0];

/**
 * 겹친 일에서 지금 말할 것을 하나 고르고, 함께 말할 것을 묶고, 말할 까닭이 없어진 것을 버린다.
 * @param list [{event, key, t, product, size, left, all: 상품이 통째로 다 나갔는지}]  @param talking 지금 말하는 상품 이름들
 */
export function settle(list, talking) {
  const stock = (e) => ["SOLD_OUT", "LOW_STOCK"].includes(e.event),
    gone = (p) => list.some((x) => x.all && x.product === p),
    alive = list.filter((e) => {
      if (e.all) return true;
      if (e.event === "ORDER")
        return !list.some(
          (x) =>
            x.event === "ORDER_RUSH" || (stock(x) && x.product === e.product),
        );
      return !e.product || !gone(e.product);
    }),
    order = (e) => rank(e, talking)[0];
  // 차례가 같으면 적게 남은 것, 나중에 온 것이 먼저다. 그것도 같으면 이름 차례라 늘 같은 답이 나온다.
  alive.sort(
    (a, b) =>
      order(a) - order(b) ||
      (a.left ?? 0) - (b.left ?? 0) ||
      b.t - a.t ||
      a.key.localeCompare(b.key),
  );
  const lead = alive[0];
  if (!lead) return null;
  const mates = alive.filter(
      (e) => e !== lead && lead.product && e.product === lead.product,
    ),
    of = (name) => mates.filter((e) => e.event === name),
    rush = alive.find((e) => e.event === "ORDER_RUSH"),
    sale = mates.find((e) => e.event.startsWith("SALE")),
    told = [lead];
  if (lead.event === "SOLD_OUT") told.push(...of("SOLD_OUT"));
  // 덧붙이는 소식은 하나다. 값이 먼저, 그다음이 남은 수다.
  if (sale) told.push(sale);
  else told.push(...of("LOW_STOCK").slice(0, 2));
  if (lead.event === "LOW_STOCK" && rush) told.push(rush);
  return { lead, told, alive, how: rank(lead, talking)[1] };
}
/** 일을 알린 뒤 하던 이야기로 돌아오는 말. */
export const RETURN = {
  상품: [
    "아까 {상품} 이야기하다 말았죠?",
    "자, 하던 {상품} 이야기 마저 할게요.",
    "어디까지 했더라. 아, {상품} 이야기요.",
    "그럼 다시 {상품} 이야기로 갈게요.",
  ],
  손님: ["{손님}님, 아까 하던 말 마저 할게요.", "다시 {손님}님 이야기요."],
  답: ["아까 답하던 거 마저 할게요.", "하던 답부터 마저 할게요."],
};
/** 쉬는 동안의 몸짓. 진행자 화면이 이 이름을 받아 그림을 고른다. */
export const POSES = ["끄덕임", "웃음", "상품 보기", "채팅 읽기", "생각하기"];

const batchim = (w) => {
  const c = w.trim().at(-1)?.charCodeAt(0) ?? 0;
  if (c >= 48 && c <= 57) return "013678".includes(w.trim().at(-1));
  if (/[A-Za-z]$/.test(w)) return /[lmnr]$/i.test(w); // L은 "엘", M은 "엠"으로 읽는다
  return c >= 0xac00 && c <= 0xd7a3 && (c - 0xac00) % 28 > 0;
};
const PAIRS = [
  ["은", "는"],
  ["이에요", "예요"],
  ["이네요", "네요"],
  ["이고", "고"],
  ["으로", "로"],
  ["이", "가"],
  ["을", "를"],
];
/** 빈칸을 채우고 조사를 맞춘다. 채울 값이 없는 칸이 있으면 null. */
export function fill(text, values) {
  let ok = true;
  const out = text.replace(
    /\{([^}]+)\}(이에요|예요|이네요|네요|이고|고(?= )|으로|로(?= )|은|는|이|가|을|를)?(?=[\s,.!?]|$|[가-힣])/g,
    (_, k, j = "") => {
      const v = values[k];
      if (v === undefined || v === null || v === "") {
        ok = false;
        return "";
      }
      const pair = PAIRS.find((x) => x.includes(j));
      return `${v}${pair ? pair[batchim(String(v)) ? 0 : 1] : j}`;
    },
  );
  return ok ? out : null;
}
