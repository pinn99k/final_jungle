import { deskProducts } from "./deskBroadcast";
import { demoProducts, type DemoProduct } from "./demoTimeline";
import type { PhotoTone } from "../products/photoTone";

/** 모의 방송의 상품은 목차와 영상 옆, 모의 구매 창의 배색을 맞춘다. */
export function demoPalette(product?: DemoProduct): PhotoTone {
  if (product === demoProducts[1]) return "iris";
  if (product === demoProducts[2]) return "mint";
  if (product && deskProducts.includes(product)) return "sky";
  return "apricot";
}
