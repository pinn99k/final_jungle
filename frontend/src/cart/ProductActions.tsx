import type { Ref } from "react";
import { OptionPicker } from "../products/OptionPicker";
import { FieldError } from "../ui/Field";
import { comma } from "../ui/format";
import { BuyButtons } from "./BuyButtons";
import type { Buying } from "./useBuying";

type Props = {
  buying: Buying;
  /** 버튼이 화면을 벗어났는지 보려고 붙인다. */
  buttons: Ref<HTMLDivElement>;
};

/** 남은 수량, 색과 크기 고르기, 담기와 사기. */
export function ProductActions({ buying, buttons }: Props) {
  const { options, soldOut, picked, pick, picker, problem, left } = buying;
  return (
    <>
      {!soldOut && (
        <p className="mt-1 text-body-14 text-gray-500 tabular-nums">
          {left === 0 ? "품절" : `${comma(left)}개 남음`}
        </p>
      )}
      <div className="mt-5 grid gap-4">
        {/* 위에 붙은 상단 바에 가리지 않게 넉넉히 띄운다. */}
        <div ref={picker} className="grid scroll-my-24 gap-4 empty:hidden">
          <OptionPicker options={options} picked={picked} onPick={pick} />
          {problem && <FieldError>{problem}</FieldError>}
        </div>
        <div ref={buttons}>
          <BuyButtons buying={buying} />
        </div>
      </div>
    </>
  );
}
