import type { LiveEvent } from "../live/store";
import type { Product } from "./products";

export const sampleProduct: Product = {
  id: 101,
  brand: "ROUND LAB",
  name: "1025 독도 토너 200ml 1+1",
  price: 15600,
  listPrice: 25200,
};

export const sampleEvents: LiveEvent[] = [
  { type: "chat", id: "c1", name: "kiki", text: "오늘 몇 시까지 해요?" },
  { type: "chat", id: "c2", name: "단비", text: "민감성인데 따가움 없나요?" },
  { type: "chat", id: "c3", name: "써니", text: "저 작년에도 샀어요" },
  {
    type: "alert",
    id: "a1",
    viewerMessage:
      '방송 중 "피부 재생"은 화장품에 쓸 수 없는 표현이에요. 상품 정보를 확인해 주세요.',
    buyerMessage:
      '구매하신 상품의 "피부 재생" 표현이 정정됐어요. 주문을 확인하거나 취소할 수 있어요.',
  },
];
