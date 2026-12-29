import { Link } from "react-router";
import { FOCUS } from "../ui/parts";
import { CATEGORIES, categoryPath } from "./categories";
import all from "./pictures/all.webp";

/** 좁은 화면에서도 한 열 단위로 넘기고 글자와 그림을 함께 누를 수 있다. */
export function CategoryRow() {
  return (
    <nav
      aria-label="카테고리"
      className="-mx-4 mt-5 grid snap-x snap-proximity scroll-px-3 auto-cols-19 grid-flow-col grid-rows-2 gap-y-3 overflow-x-auto px-3 py-1 [scrollbar-width:none] md:mx-0 md:mt-7 md:auto-cols-fr md:px-0 lg:grid-rows-1"
    >
      {[["전체", null] as const, ...CATEGORIES].map(([name, picture]) => (
        <Link
          key={name}
          to={categoryPath(picture === null ? null : name)}
          className={`group flex min-w-0 snap-start flex-col items-center gap-1 rounded-xl py-1 text-caption-13 font-semibold whitespace-nowrap lg:max-[72rem]:text-caption-12 hover:text-brand-600 focus-visible:-outline-offset-2! ${FOCUS}`}
        >
          <span className="grid size-14 place-items-center rounded-xl group-hover:bg-brand-50 motion-safe:transition-colors lg:max-[72rem]:size-12 xl:size-16">
            <img
              src={picture ?? all}
              alt=""
              className="size-full motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-110 motion-safe:group-hover:-rotate-6 motion-safe:group-focus-visible:scale-110"
            />
          </span>
          {name}
        </Link>
      ))}
    </nav>
  );
}
