import type { Broadcast } from "./broadcasts";
import type { LatestWarning } from "./monitor";
import type { Order } from "./orders";
import type { Product } from "./products";

export const sampleProducts: Product[] = [
  {
    id: 101,
    brand: "모아결",
    name: "수분 진정 토너 200ml 1+1",
    price: 15600,
    listPrice: 25200,
    stock: 412,
    category: "토너·패드",
    shape: "bottle",
  },
  {
    id: 102,
    brand: "온새결",
    name: "촉촉 히알루론산 세럼 50ml",
    price: 13900,
    listPrice: 23500,
    category: "세럼·앰플",
    shape: "dropper",
  },
  {
    id: 103,
    brand: "담은결",
    name: "물빛 틴트 04 자몽",
    price: 9100,
    listPrice: 13000,
    category: "메이크업",
    shape: "tube",
  },
  {
    id: 104,
    brand: "도톰결",
    name: "어성초 수딩 크림 100ml",
    price: 18800,
    listPrice: 29000,
    category: "크림",
    shape: "jar",
  },
  {
    id: 105,
    brand: "모아결",
    name: "약산성 토너 패드 70매",
    price: 17500,
    listPrice: 25800,
    stock: 230,
    category: "토너·패드",
    shape: "jar",
  },
  {
    id: 106,
    brand: "온새결",
    name: "판테놀 진정 앰플 30ml",
    price: 21000,
    listPrice: 28000,
    category: "세럼·앰플",
    shape: "dropper",
  },
  {
    id: 107,
    brand: "담은결",
    name: "가벼운 선크림 50ml",
    price: 16200,
    listPrice: 21000,
    category: "선케어",
    shape: "tube",
  },
  {
    id: 108,
    brand: "도톰결",
    name: "촘촘 거품 클렌저 150ml",
    price: 9900,
    listPrice: 14000,
    category: "클렌징",
    shape: "tube",
  },
  {
    id: 109,
    brand: "모아결",
    name: "세안 뒤 클렌징 워터 300ml",
    price: 12400,
    listPrice: 12400,
    stock: 0,
    category: "클렌징",
    shape: "bottle",
  },
  {
    id: 110,
    brand: "온새결",
    name: "수분 가득 마스크팩 10매",
    price: 11000,
    listPrice: 20000,
    category: "마스크팩",
    shape: "jar",
  },
  {
    id: 111,
    brand: "담은결",
    name: "보송 쿠션 21호",
    price: 19900,
    listPrice: 35000,
    category: "메이크업",
    shape: "jar",
  },
  {
    id: 112,
    brand: "도톰결",
    name: "밤사이 보습 크림 50ml",
    price: 24900,
    listPrice: 24900,
    category: "크림",
    shape: "jar",
  },
];

const [toner, serum, tint, cream, pad] = sampleProducts;

// 방송 상태를 하나씩 열어 볼 수 있게 섞어 두었다. 주소는 README에 있다.
export const sampleBroadcasts: Broadcast[] = [
  {
    id: 42,
    title: "진정 토너 1+1, 오늘 방송에서만",
    company: "모아결",
    host: "하윤",
    startsAt: "2026-12-28T19:00:00+09:00",
    minutes: 60,
    status: "LIVE",
    featuredProductId: 101,
    products: [
      { ...toner, remaining: 37, dealQuantity: 100 },
      { ...serum, remaining: 50 },
      { ...tint, remaining: null },
      { ...cream, remaining: null },
    ],
  },
  {
    id: 43,
    title: "겨울 보습 루틴 라이브",
    company: "온새결",
    host: "정민",
    startsAt: "2026-12-28T19:10:00+09:00",
    minutes: 60,
    status: "LIVE",
    featuredProductId: 102,
    products: [{ ...serum, remaining: 24 }],
  },
  {
    id: 44,
    title: "틴트 12종 발색 전부 보여드림",
    company: "담은결",
    host: "서아",
    startsAt: "2026-12-28T19:20:00+09:00",
    minutes: 60,
    status: "LIVE",
    featuredProductId: 103,
    products: [{ ...tint, remaining: 0 }],
  },
  {
    id: 45,
    title: "진정 크림 비교 리뷰",
    company: "도톰결",
    host: "도윤",
    startsAt: "2026-12-28T19:30:00+09:00",
    minutes: 60,
    status: "LIVE",
    featuredProductId: 104,
    products: [{ ...cream, remaining: 12 }],
  },
  {
    id: 46,
    title: "세안 뒤 3분, 토너와 세럼 순서",
    company: "모아결",
    host: "하윤",
    startsAt: "2026-12-30T19:00:00+09:00",
    minutes: 60,
    status: "SCHEDULED",
    featuredProductId: 101,
    products: [
      { ...toner, remaining: 100, dealQuantity: 100 },
      { ...serum, remaining: 50, dealQuantity: 50 },
      { ...pad, remaining: null },
    ],
  },
  {
    id: 47,
    title: "건조한 날 수딩 크림 바르는 법",
    company: "도톰결",
    host: "도윤",
    startsAt: "2026-12-21T19:00:00+09:00",
    minutes: 60,
    status: "ENDED",
    featuredProductId: 104,
    products: [{ ...cream, remaining: 8 }],
  },
];

export const sampleCorrections: Order["corrections"] = [
  {
    id: "a1",
    message:
      '방송 중 "피부 재생" 표현이 정정됐어요. 화장품에 쓸 수 없는 의약품 오인 표현이에요.',
  },
  {
    id: "a2",
    message:
      '방송 중 "여드름 치료" 표현이 정정됐어요. 화장품에 쓸 수 없는 의약품 오인 표현이에요.',
  },
];

const pastBroadcast = { id: 41, title: "겨울철 수딩 크림 고르는 법" };

export const sampleOrders: Order[] = [
  {
    id: 3,
    number: "20261222-0003",
    orderedAt: "2026-12-22T20:14:00+09:00",
    status: "PAID",
    product: cream,
    quantity: 1,
    broadcast: pastBroadcast,
    corrections: sampleCorrections,
  },
  {
    id: 2,
    number: "20261220-0002",
    orderedAt: "2026-12-20T11:32:00+09:00",
    status: "PAID",
    product: tint,
    quantity: 2,
    corrections: [],
  },
  {
    id: 1,
    number: "20261218-0001",
    orderedAt: "2026-12-18T21:05:00+09:00",
    status: "CANCELLED",
    product: serum,
    quantity: 1,
    corrections: [],
  },
];

/** 방송 번호별 최근 경고 */
export const sampleLatestWarnings: Record<number, LatestWarning | undefined> = {
  42: {
    reason: "의약품 오인 표현 · 식약처 기준",
    quote: "여드름 치료에 좋아요",
    at: "2026-12-28T19:42:00+09:00",
  },
  44: {
    reason: "상품 정보와 다름 · 상품 DB 기준",
    quote: "전 색상 자외선 차단 돼요",
    at: "2026-12-28T19:31:00+09:00",
  },
};
