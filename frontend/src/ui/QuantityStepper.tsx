import type { ReactNode } from "react";
import { MinusIcon, PlusIcon } from "./icons";
import { FOCUS } from "./parts";

type Props = {
  /** 무엇의 수량인지. 화면을 읽어 주는 프로그램만 읽는다. */
  label: string;
  quantity: number;
  /** 늘릴 수 있는 만큼. */
  max: number;
  disabled?: boolean;
  onChange: (quantity: number) => void;
};

/** 하나씩 줄이고 늘린다. 1보다 줄이지 않는다. */
export function QuantityStepper({
  label,
  quantity,
  max,
  disabled = false,
  onChange,
}: Props) {
  return (
    <div
      role="group"
      aria-label={label}
      className="flex w-fit items-center rounded-lg border border-gray-300"
    >
      <Step
        label="하나 줄이기"
        disabled={disabled || quantity <= 1 || max === 0}
        // 가진 것보다 많으면 한 번에 가진 만큼으로 줄인다.
        onClick={() => onChange(Math.min(quantity - 1, max))}
      >
        <MinusIcon className="size-4" />
      </Step>
      <span
        aria-live="polite"
        className="min-w-6 text-center text-body-15 tabular-nums"
      >
        {quantity}
      </span>
      <Step
        label="하나 늘리기"
        disabled={disabled || quantity >= max}
        onClick={() => onChange(quantity + 1)}
      >
        <PlusIcon className="size-4" />
      </Step>
    </div>
  );
}

function Step({
  label,
  disabled,
  onClick,
  children,
}: {
  label: string;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className={`flex size-11 items-center justify-center rounded-lg hover:bg-gray-100 disabled:bg-transparent disabled:text-gray-400 ${FOCUS}`}
    >
      {children}
    </button>
  );
}
