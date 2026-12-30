import { Link } from "react-router";
import { FOCUS } from "../ui/parts";
import { CATEGORIES, categoryPath } from "./categories";
import all from "./pictures/all.webp";

/** 좁은 화면에서도 한 열 단위로 넘기고 글자와 그림을 함께 누를 수 있다. */
export function CategoryRow({
  active = false,
  keep,
}: {
  active?: boolean;
  /** 카테고리를 바꿔도 남길 순서와 가격. */
  keep?: URLSearchParams;
}) {
  return (
    <nav
      aria-label="카테고리"
      className="category-row snap-x snap-proximity overflow-x-auto [scrollbar-width:none]"
    >
      {[["전체", null] as const, ...CATEGORIES].map(([name, picture]) => (
        <Link
          key={name}
          aria-current={active && !picture ? "page" : undefined}
          to={categoryPath(picture === null ? null : name, null, keep)}
          className={`group flex min-w-0 snap-start flex-col items-center gap-1 rounded-xl py-1 text-caption-13 font-semibold whitespace-nowrap lg:max-[72rem]:text-caption-12 hover:text-brand-600 focus-visible:-outline-offset-2! ${FOCUS}`}
        >
          <span className="grid size-14 place-items-center rounded-xl group-hover:bg-brand-50 motion-safe:transition-colors lg:max-[72rem]:size-12 xl:size-16">
            <img src={picture ?? all} alt="" className="size-full" />
          </span>
          {name}
        </Link>
      ))}
    </nav>
  );
}
