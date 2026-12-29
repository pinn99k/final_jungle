export const demoDuration = 1050;
export const demoVideo = "/demo/ai-timeline.mp4";

export type DemoProduct = {
  name: string;
  price: number;
  image: string;
  seller: string;
};

const seller = "원주허브이야기";
export const demoProducts: DemoProduct[] = [
  { name: "아침연한 생활세트", price: 19200, image: "/demo/set.jpg", seller },
  { name: "아침연한 비누", price: 6000, image: "/demo/soap.jpg", seller },
  { name: "아침연한 치약", price: 4500, image: "/demo/toothpaste.jpg", seller },
];
export type Scene = {
  product: DemoProduct;
  topic: string;
  at: number;
  seek: number;
  until: number;
};

// 이 녹화본에서 미리 찾은 주제와 시각만 묶는다. 발언 원문은 배포하지 않는다.
// 설명 시작, 눌렀을 때 재생할 시각, 상품 표시 종료 순서이며 단위는 초다.
function scene(
  product: DemoProduct,
  topic: string,
  at: number,
  seek: number,
  until: number,
): Scene {
  return { product, topic, at, seek, until };
}
const [set, soap, toothpaste] = demoProducts;
export const scenes = [
  scene(set, "세트 소개", 12.34, 12.34, 30.2),
  scene(set, "성분", 18.28, 15.28, 30.2),
  scene(set, "상품 구성", 35.94, 35.94, 45.3),
  scene(soap, "향 종류", 87.14, 87.14, 112.14),
  scene(soap, "피부 타입", 113.5, 113.5, 138.5),
  scene(soap, "향 종류", 140.36, 140.36, 165.36),
  scene(soap, "외형·크기", 150.56, 150.56, 175.56),
  scene(soap, "성분", 220.96, 220.96, 245.96),
  scene(soap, "향 종류", 259.32, 259.32, 284.32),
  scene(soap, "외형·크기", 266, 266, 291),
  scene(soap, "피부 타입", 277.34, 277.34, 302.34),
  scene(soap, "사용법", 327.76, 327.76, 352.76),
  scene(soap, "성분", 350.8, 350.8, 375.8),
  scene(soap, "사용법", 358.44, 355.44, 383.44),
  scene(soap, "피부 타입", 383.86, 383.86, 399.2),
  scene(set, "상품 구성", 399.2, 399.2, 421.04),
  scene(soap, "향 종류", 440.56, 440.56, 465.56),
  scene(soap, "사용법", 457.56, 457.56, 482.56),
  scene(soap, "성분", 488.36, 488.36, 503.5),
  scene(soap, "피부 타입", 497.8, 497.8, 503.5),
  scene(soap, "향 종류", 510.2, 510.2, 535.2),
  scene(soap, "피부 타입", 533.62, 533.62, 558.62),
  scene(soap, "외형·크기", 566.72, 566.72, 591.72),
  scene(soap, "외형·크기", 593.8, 593.8, 618.8),
  scene(soap, "거품·사용감", 605.46, 605.46, 630.46),
  scene(soap, "사용법", 636.38, 636.38, 661.38),
  scene(soap, "거품·사용감", 668.96, 668.96, 682.26),
  scene(set, "상품 구성", 689.76, 689.76, 697.8),
  scene(toothpaste, "성분", 706.74, 706.74, 731.74),
  scene(toothpaste, "향·사용감", 712.72, 709.72, 737.72),
  scene(toothpaste, "용량·용기", 716.78, 713.78, 739.82),
  scene(toothpaste, "사용 대상", 720.96, 717.96, 739.82),
  scene(toothpaste, "용량·용기", 746.94, 746.94, 768.3),
  scene(toothpaste, "향·사용감", 794.12, 794.12, 819.12),
  scene(toothpaste, "용량·용기", 799.38, 796.38, 824.38),
  scene(toothpaste, "제형·시연", 833.5, 833.5, 858.5),
  scene(toothpaste, "향·사용감", 841.64, 841.64, 861.56),
  scene(toothpaste, "성분", 845.42, 842.42, 861.56),
  scene(toothpaste, "향·사용감", 865.64, 865.64, 890.64),
  scene(toothpaste, "성분", 870.6, 867.6, 895.6),
  scene(toothpaste, "향·사용감", 904.4, 904.4, 929.4),
  scene(toothpaste, "성분", 912.02, 909.02, 937.02),
  scene(toothpaste, "사용 대상", 917.88, 914.88, 942.88),
  scene(set, "상품 구성", 956.72, 956.72, 971.92),
  scene(set, "가격·할인", 1032.24, 1032.24, 1040.86),
];

export const demoChapters = demoProducts.map((product) => {
  const topics = new Map<string, Scene[]>();
  for (const row of scenes) {
    if (row.product !== product) continue;
    const times = topics.get(row.topic) ?? [];
    times.push(row);
    topics.set(row.topic, times);
  }
  return { product, topics: [...topics] };
});

export function sceneAt(seconds: number, picked?: Scene) {
  // 클릭으로 몇 초 먼저 재생할 때는 직전 설명 대신 방금 고른 장면을 표시한다.
  if (picked && seconds >= picked.seek && seconds < picked.at) return picked;
  const last = scenes.findLast((row) => row.at <= seconds);
  return last && seconds < last.until ? last : undefined;
}

export function replayAt(seconds: number, picked?: Scene) {
  const active = sceneAt(seconds, picked);
  const next = active ? undefined : scenes.find((row) => row.seek > seconds);

  // 같은 상품 설명 사이에는 표지만 유지한다. 구매와 목차 선택은 active만 따른다.
  const between =
    next &&
    scenes.findLast((row) => row.at <= seconds)?.product === next.product;
  const cover = active?.product ?? (between ? next.product : demoProducts[0]);
  return { active, next, cover };
}
