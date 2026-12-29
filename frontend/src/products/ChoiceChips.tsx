import { useState } from "react";
import { Link } from "react-router";
import { FOCUS } from "../ui/parts";

/** 컴퓨터에서 처음에 보이는 수. 한 줄쯤 된다. 휴대폰은 옆으로 넘기므로 다 보인다. */
const FIRST = 10;

type Choice = { name: string; to: string; isCurrent: boolean };

/** 메뉴나 저장한 주소에서 들어와도 고른 항목이 보이게 한다. 화면 전체를 옮기면 보던 상품을 놓친다. */
function revealChoice(link: HTMLAnchorElement | null) {
  const row = link?.closest("ul");
  if (!link || !row) return;
  const reveal = () => {
    if (row.scrollWidth <= row.clientWidth) return;
    const bounds = row.getBoundingClientRect();
    const choice = link.getBoundingClientRect();
    if (choice.left < bounds.left + 4 || choice.right > bounds.right - 4) {
      row.scrollLeft +=
        choice.left - bounds.left - (bounds.width - choice.width) / 2;
    }
  };
  reveal();
  const resize = new ResizeObserver(reveal);
  resize.observe(row);
  return () => resize.disconnect();
}

/** 제목 아래의 둥근 버튼 한 줄. 카테고리나 그 안의 종류를 바꾼다. */
export function ChoiceChips({
  label,
  choices,
  inPlace,
}: {
  label: string;
  choices: Choice[];
  /** 보던 자리에서 아래의 것만 바꾼다. 화면을 맨 위로 옮기지도, 방문 기록을 쌓지도 않는다. */
  inPlace?: boolean;
}) {
  const [open, setOpen] = useState(false);
  // 하나만 숨기면 '더 보기'가 차지하는 자리가 더 크다.
  const folds = choices.length > FIRST + 1;
  return (
    <ul
      aria-label={label}
      className="-mx-4 flex min-h-13 gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:max-lg:-mx-8 md:max-lg:px-8 lg:mx-0 lg:flex-wrap lg:overflow-visible lg:px-0"
    >
      {choices.map(({ name, to, isCurrent }, index) => (
        <li
          key={to}
          className={
            !folds || open || index < FIRST || isCurrent ? "" : "lg:hidden"
          }
        >
          <Link
            ref={isCurrent ? revealChoice : undefined}
            to={to}
            replace={inPlace}
            preventScrollReset={inPlace}
            aria-current={isCurrent ? "true" : undefined}
            className={`flex min-h-11 items-center rounded-full bg-gray-100 px-4 text-body-14 font-semibold whitespace-nowrap hover:text-brand-600 hover:bg-brand-50 aria-[current]:bg-brand-500 aria-[current]:font-extrabold aria-[current]:text-gray-900 motion-safe:transition-colors ${FOCUS}`}
          >
            {name}
          </Link>
        </li>
      ))}
      {folds && (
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
