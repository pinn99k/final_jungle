import { Link } from "react-router";
import { AllIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { CATEGORIES, categoryPath } from "./categories";

/** 첫 화면의 그림 카테고리. 누르면 그 카테고리의 상품을 모아 보는 화면으로 간다. */
export function CategoryRow() {
  return (
    <nav
      aria-label="카테고리"
      className="-mx-4 mt-6 grid auto-cols-19 grid-flow-col grid-rows-2 gap-y-3 overflow-x-auto px-3 py-1 [scrollbar-width:none] md:mx-0 md:mt-8 md:auto-cols-fr md:px-0 lg:grid-rows-1"
    >
      {[["전체", null] as const, ...CATEGORIES].map(([name, picture]) => (
        <Link
          key={name}
          to={categoryPath(picture === null ? null : name)}
          className={`group flex min-w-0 flex-col items-center gap-2 rounded-xl text-caption-13 whitespace-nowrap ${FOCUS}`}
        >
          <span className="flex size-16 items-center justify-center overflow-hidden rounded-full bg-gray-100 p-2 group-hover:bg-gray-200">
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
        </Link>
      ))}
    </nav>
  );
}
