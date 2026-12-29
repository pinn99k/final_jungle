import { demoProducts, type DemoProduct } from "./demoTimeline";
import type { PhotoTone } from "../products/photoTone";

/** 녹화본에 실린 세 상품은 목차와 영상 옆, 모의 구매 창의 배색을 맞춘다. */
export function demoPalette(product?: DemoProduct): PhotoTone {
  if (product === demoProducts[1]) return "iris";
  if (product === demoProducts[2]) return "mint";
  return "apricot";
}
