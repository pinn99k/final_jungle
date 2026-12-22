import type { Order } from "../pages/OrderPage";
import type { Broadcast } from "./broadcasts";
import type { Product } from "./products";

export const sampleProducts: Product[] = [
  {
    id: 101,
    brand: "모아결",
    name: "수분 진정 토너 200ml 1+1",
    price: 15600,
    listPrice: 25200,
    shape: "bottle",
  },
  {
    id: 102,
    brand: "온새결",
    name: "촉촉 히알루론산 세럼 50ml",
    price: 13900,
    listPrice: 23500,
    shape: "dropper",
  },
  {
    id: 103,
    brand: "담은결",
    name: "물빛 틴트 04 자몽",
    price: 9100,
    listPrice: 13000,
    shape: "tube",
  },
  {
    id: 104,
    brand: "도톰결",
    name: "어성초 수딩 크림 100ml",
    price: 18800,
    listPrice: 29000,
    shape: "jar",
  },
];

export const sampleOrder: Order = {
  number: "20261222-0042",
  status: "PAID",
  product: sampleProducts[0],
  quantity: 1,
  broadcastTitle: "진정 토너 1+1, 오늘 방송에서만",
  corrections: [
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
  ],
};

const [toner, serum, tint, cream] = sampleProducts;

// 방송 상태를 하나씩 열어 볼 수 있게 섞어 두었다. 주소는 README에 있다.
export const sampleBroadcasts: Broadcast[] = [
  {
    id: 42,
    title: "진정 토너 1+1, 오늘 방송에서만",
    company: "모아결",
    host: "하윤",
    startsAt: "2026-12-28T19:00:00+09:00",
    status: "LIVE",
    featuredProductId: 101,
    products: [
      { ...toner, remaining: 37 },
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
    status: "SCHEDULED",
    featuredProductId: 101,
    products: [
      { ...toner, remaining: 100 },
      { ...serum, remaining: 50 },
    ],
  },
  {
    id: 47,
    title: "건조한 날 수딩 크림 바르는 법",
    company: "도톰결",
    host: "도윤",
    startsAt: "2026-12-21T19:00:00+09:00",
    status: "ENDED",
    featuredProductId: 104,
    products: [{ ...cream, remaining: 8 }],
  },
];
