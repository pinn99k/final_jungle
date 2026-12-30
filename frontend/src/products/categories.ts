import appliance from "./pictures/appliance.webp";
import beauty from "./pictures/beauty.webp";
import car from "./pictures/car.webp";
import digital from "./pictures/digital.webp";
import fashion from "./pictures/fashion.webp";
import food from "./pictures/food.webp";
import furniture from "./pictures/furniture.webp";
import health from "./pictures/health.webp";
import hobby from "./pictures/hobby.webp";
import kids from "./pictures/kids.webp";
import kitchen from "./pictures/kitchen.webp";
import living from "./pictures/living.webp";
import pet from "./pictures/pet.webp";
import sports from "./pictures/sports.webp";
import stationery from "./pictures/stationery.webp";

/**
 * 손님에게 보이는 카테고리와 그림. 이름은 서버가 쓰는 것과 같다(backend의 ProductCategory). 상품이 없어도 늘 같은 자리에
 * 둔다.
 */
export const CATEGORIES = [
  ["패션", fashion],
  ["가구·침구", furniture],
  ["가전", appliance],
  ["주방", kitchen],
  ["생활", living],
  ["디지털", digital],
  ["뷰티", beauty],
  ["식품", food],
  ["스포츠·캠핑", sports],
  ["반려동물", pet],
  ["유아·장난감", kids],
  ["문구·도서", stationery],
  ["취미·악기", hobby],
  ["건강", health],
  ["자동차용품", car],
];

/** 고르지 않은 것은 null이다. 둘 다 고르지 않으면 전체 상품이다. keep은 옮겨 가도 남길 순서와 가격이다. */
export function categoryPath(
  name: string | null,
  kindId: number | null = null,
  keep?: URLSearchParams,
) {
  const path = name === null ? "" : `/${encodeURIComponent(name)}`;
  const params = new URLSearchParams(keep);
  if (kindId !== null) params.set("kind", String(kindId));
  return `/categories${path}${params.size > 0 ? `?${params}` : ""}`;
}
