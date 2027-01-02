export const directions = ["정면", "측면", "후면"] as const;
export type Direction = (typeof directions)[number];
export type Line = { direction: Direction; text: string };

export function sampleScript(product: { name: string; price: number }): Line[] {
  const name = product.name.replace(/[\p{C}\p{Z}]+/gu, " ").trim();
  return [
    {
      direction: "정면",
      text:
        name && name.length <= 50
          ? `지금 보시는 상품은 ${name}입니다. 정면부터 함께 볼게요.`
          : "지금 소개할 상품의 정면부터 함께 볼게요.",
    },
    {
      direction: "측면",
      text: "이번에는 옆모습이에요. 측면에서 보이는 모양도 살펴보세요.",
    },
    {
      direction: "후면",
      text: `마지막으로 뒷모습을 보여 드릴게요. 가격은 ${product.price.toLocaleString("ko-KR")}원입니다.`,
    },
  ];
}
