import { deskProducts } from "./deskBroadcast";
import { demoProducts, type DemoProduct } from "./demoTimeline";

/** 모의 방송의 상품은 목차와 영상 옆, 모의 구매 창의 배색을 맞춘다. 색은 src/ui/palette.css에 있다. */
export function demoPalette(
  product?: DemoProduct,
): "apricot" | "clay" | "moss" | "plum" {
  if (product && deskProducts.includes(product)) return "apricot";
  if (product === demoProducts[1]) return "moss";
  if (product === demoProducts[2]) return "plum";
  return "clay";
}
