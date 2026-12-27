import type { LiveBroadcast } from "../api/broadcasts";
import { FOCUS } from "../ui/parts";

type Props = {
  broadcasts: LiveBroadcast[];
  /** 고르지 않았으면 null. */
  selected: string | null;
  onSelect: (name: string | null) => void;
};

/** 지금 방송이 있는 카테고리만 보인다. 눌러도 아무것도 없는 버튼은 두지 않는다. */
export function Categories({ broadcasts, selected, onSelect }: Props) {
  const names = new Set(broadcasts.flatMap(({ categories }) => categories));
  if (names.size === 0 && selected === null) {
    // 종류를 적지 않은 방송뿐이어도 자리는 둔다. 없애면 아래의 상품이 올라온다.
    return broadcasts.length > 0 && <div className="mb-4 h-11 md:mb-0" />;
  }
  // 고른 카테고리의 방송이 모두 끝나도 버튼은 남긴다. 사라지면 무엇을 골랐는지 알 수 없다.
  if (selected !== null) names.add(selected);
  // 10초마다 다시 읽는다. 이름 순서로 두어야 누르려던 버튼이 자리를 옮기지 않는다.
  const sorted = [...names].sort((a, b) => a.localeCompare(b, "ko"));

  return (
    <div
      role="group"
      aria-label="카테고리"
      className="-mx-4 -mt-1 mb-3 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:-m-1 md:p-1"
    >
      {[null, ...sorted].map((name) => (
        <button
          key={name ?? ""}
          type="button"
          aria-pressed={name === selected}
          onClick={() => onSelect(name)}
          className={`min-h-11 max-w-full shrink-0 truncate rounded-full border border-gray-300 bg-white px-4 text-body-14 hover:bg-gray-100 aria-pressed:border-gray-900 aria-pressed:bg-gray-900 aria-pressed:font-bold aria-pressed:text-white ${FOCUS}`}
        >
          {name ?? "전체"}
        </button>
      ))}
    </div>
  );
}
