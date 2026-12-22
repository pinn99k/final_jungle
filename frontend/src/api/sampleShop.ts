import type { BroadcastSummary } from "../components/BroadcastCard";
import type { Order } from "../pages/OrderPage";
import type { Product } from "./products";
import { sampleProduct } from "./sample";

export const sampleBroadcasts: BroadcastSummary[] = [
  { id: 42, title: "독도 토너 1+1, 오늘 방송에서만", host: "하윤" },
  { id: 43, title: "겨울 보습 루틴 라이브", host: "정민" },
  { id: 44, title: "틴트 12종 발색 전부 보여드림", host: "서아" },
  { id: 45, title: "진정 크림 비교 리뷰", host: "도윤" },
];

export const sampleProducts: Product[] = [
  sampleProduct,
  {
    id: 102,
    brand: "TORRIDEN",
    name: "다이브인 저분자 히알루론산 세럼 50ml",
    price: 13900,
    listPrice: 23500,
  },
  {
    id: 103,
    brand: "ROM&ND",
    name: "쥬시 래스팅 틴트 #25 베어 그레이프",
    price: 9100,
    listPrice: 13000,
  },
  {
    id: 104,
    brand: "ANUA",
    name: "어성초 77 수딩 크림 100ml",
    price: 18800,
    listPrice: 29000,
  },
];

export const sampleOrder: Order = {
  number: "20261222-0042",
  status: "PAID",
  product: sampleProduct,
  quantity: 1,
  broadcastTitle: "독도 토너 1+1, 오늘 방송에서만",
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
