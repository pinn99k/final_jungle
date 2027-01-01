import { useId } from "react";
import type { OptionOnSale } from "../api/products";
import {
  availableInstead,
  findOption,
  namesOf,
  type Picked,
} from "./optionChoice";

type Props = {
  options: OptionOnSale[];
  picked: Picked;
  onPick: (picked: Picked) => void;
};

/**
 * 살 색과 크기를 고른다(R-809). 색은 남은 크기가 하나라도 있으면 고를 수 있고, 크기는 고른 색에 남은 것만 고를 수
 * 있다. 나누지 않고 파는 상품이면 아무것도 없다.
 */
export function OptionPicker({ options, picked, onPick }: Props) {
  const colors = namesOf(options, "color");
  const alternatives = availableInstead(options, picked);
  const sizes = namesOf(options, "size");
  /** 고를 수 없으면 그 까닭. */
  const problemOf = (color: string | null, size: string | null) => {
    const sold = options.filter(
      (option) =>
        (color === null || option.color === color) &&
        (size === null || option.size === size),
    );
    if (sold.length === 0) return "없음";
    return sold.every(({ stock }) => stock === 0) ? "품절" : "";
  };

  return (
    <>
      <Names
        label="색상"
        names={colors}
        chosen={picked.color}
        problemOf={(color) => problemOf(color, null)}
        onChoose={(color) => {
          // 바꾼 색에 그 크기가 없으면 다시 고르게 한다.
          const still = findOption(options, { ...picked, color })?.stock;
          onPick({ color, size: still ? picked.size : null });
        }}
      />
      <Names
        label="크기"
        names={sizes}
        chosen={picked.size}
        problemOf={(size) => problemOf(picked.color, size)}
        onChoose={(size) => onPick({ ...picked, size })}
      />
      {alternatives.length > 0 && (
        <div
          role="status"
          className="rounded-xl bg-brand-50 px-3 py-2 text-body-14 break-keep wrap-anywhere text-gray-900"
        >
          {alternatives.slice(0, 3).map(({ color, size, colors }) => (
            <p key={JSON.stringify([color, size])}>
              <b>
                {color} {size}
              </b>{" "}
              품절 · {colors.slice(0, 3).join(", ")} 색상으로 고를 수 있어요.
            </p>
          ))}
        </div>
      )}
    </>
  );
}

function Names({
  label,
  names,
  chosen,
  problemOf,
  onChoose,
}: {
  label: string;
  names: string[];
  chosen: string | null;
  problemOf: (name: string) => string;
  onChoose: (name: string) => void;
}) {
  const id = useId();
  if (names.length === 0) return null;
  return (
    <div role="radiogroup" className="option-list" aria-labelledby={id}>
      <p id={id} className="text-body-14 font-extrabold">
        {label}
      </p>
      <div className="mt-2 flex flex-wrap gap-2">
        {names.map((name) => {
          const problem = problemOf(name);
          return (
            <label
              key={name}
              className="relative flex min-h-11 min-w-11 cursor-pointer items-center justify-center rounded-xl border border-gray-300 px-3.5 text-body-14 font-medium wrap-anywhere hover:bg-gray-100 has-checked:border-gray-900 has-checked:bg-gray-900 has-checked:font-bold motion-safe:transition-colors has-checked:text-white has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-gray-900 has-disabled:cursor-not-allowed has-disabled:bg-gray-100 has-disabled:text-gray-400"
            >
              <input
                type="radio"
                name={id}
                checked={name === chosen}
                disabled={problem !== ""}
                onChange={() => onChoose(name)}
                className="sr-only"
              />
              <span className={problem && "line-through"}>{name}</span>
              {problem && (
                <span className="ml-1 text-caption-12">{problem}</span>
              )}
            </label>
          );
        })}
      </div>
    </div>
  );
}
