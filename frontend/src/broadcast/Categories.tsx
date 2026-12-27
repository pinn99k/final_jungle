import { AllIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import appliance from "./categories/appliance.webp";
import beauty from "./categories/beauty.webp";
import car from "./categories/car.webp";
import digital from "./categories/digital.webp";
import fashion from "./categories/fashion.webp";
import food from "./categories/food.webp";
import furniture from "./categories/furniture.webp";
import health from "./categories/health.webp";
import kids from "./categories/kids.webp";
import kitchen from "./categories/kitchen.webp";
import living from "./categories/living.webp";
import pet from "./categories/pet.webp";
import sports from "./categories/sports.webp";
import stationery from "./categories/stationery.webp";

/** 이름은 서버가 방송에 붙여 주는 카테고리와 같다(product_kinds.domain, 옷과 신발과 가방은 '패션'). */
const CATEGORIES = [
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
  ["건강", health],
  ["자동차용품", car],
];

type Props = {
  selected: string | null;
  onSelect: (category: string | null) => void;
};

/** 그림이 있는 카테고리. 늘 같은 것을 같은 자리에 두어, 방송이 켜지고 끝나도 누르려던 것이 움직이지 않는다. */
export function Categories({ selected, onSelect }: Props) {
  return (
    <div
      role="group"
      aria-label="카테고리"
      className="-mx-4 mt-6 grid auto-cols-19 grid-flow-col grid-rows-2 gap-y-3 overflow-x-auto px-3 py-1 [scrollbar-width:none] md:mx-0 md:mt-8 md:auto-cols-fr md:px-0 lg:grid-rows-1"
    >
      {[["전체", null] as const, ...CATEGORIES].map(([name, picture]) => {
        const value = picture === null ? null : name;
        return (
          <button
            key={name}
            type="button"
            aria-pressed={value === selected}
            onClick={() => onSelect(value)}
            className={`group flex min-w-0 flex-col items-center gap-2 rounded-xl text-caption-13 whitespace-nowrap aria-pressed:font-bold ${FOCUS}`}
          >
            <span className="flex size-16 items-center justify-center rounded-xl bg-gray-100 group-hover:bg-gray-200 group-aria-pressed:outline-2 group-aria-pressed:outline-gray-900 lg:size-14 xl:size-16">
              {picture === null ? (
                <AllIcon />
              ) : (
                // 흰 바탕의 사진을 회색 칸에 곱해 물건만 남은 것처럼 보이게 한다.
                <img
                  src={picture}
                  alt=""
                  className="size-full mix-blend-multiply"
                />
              )}
            </span>
            {name}
          </button>
        );
      })}
    </div>
  );
}
