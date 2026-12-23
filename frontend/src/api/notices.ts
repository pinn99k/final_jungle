/** 화장품 고시 정보의 항목. 상품 등록과 상품 상세가 같은 순서로 쓴다. */
export const noticeNames = [
  "용량·중량",
  "제품 주요 사양",
  "사용기한",
  "사용방법",
  "제조업자·판매업자",
  "제조국",
  "전성분",
  "주의사항",
  "품질보증기준",
] as const;

export type Notice = { name: string; value: string };
