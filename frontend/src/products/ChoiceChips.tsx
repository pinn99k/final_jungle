import { useState } from "react";
import { Link } from "react-router";
import { FOCUS } from "../ui/parts";

/** 컴퓨터에서 처음에 보이는 수. 한 줄쯤 된다. 휴대폰은 옆으로 넘기므로 다 보인다. */
const FIRST = 10;

type Choice = { name: string; to: string; isCurrent: boolean };

/** 제목 아래의 둥근 버튼 한 줄. 카테고리나 그 안의 종류를 바꾼다. */
export function ChoiceChips({
  label,
  choices,
  replace,
}: {
  label: string;
  choices: Choice[];
  /** 고를 때마다 방문 기록을 쌓지 않는다. */
  replace?: boolean;
}) {
  const [open, setOpen] = useState(false);
  return (
    <ul
      aria-label={label}
      className="-mx-4 flex min-h-13 gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:max-lg:-mx-8 md:max-lg:px-8 lg:mx-0 lg:flex-wrap lg:overflow-visible lg:px-0"
    >
      {choices.map(({ name, to, isCurrent }, index) => (
        <li
          key={to}
          className={open || index < FIRST || isCurrent ? "" : "lg:hidden"}
        >
          <Link
            to={to}
            replace={replace}
            aria-current={isCurrent ? "true" : undefined}
            className={`flex min-h-11 items-center rounded-full border border-gray-300 px-4 text-body-14 whitespace-nowrap hover:bg-gray-100 aria-[current]:border-gray-900 aria-[current]:bg-gray-900 aria-[current]:font-bold aria-[current]:text-white ${FOCUS}`}
          >
            {name}
          </Link>
        </li>
      ))}
      {choices.length > FIRST && (
        <li className="max-lg:hidden">
          <button
            type="button"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
            className={`min-h-11 rounded-full px-3 text-body-14 font-bold text-brand-600 ${FOCUS}`}
          >
            {open ? "접기" : "더 보기"}
          </button>
        </li>
      )}
    </ul>
  );
}
