import { type ComponentProps, useId } from "react";

type Props = ComponentProps<"select"> & {
  label: string;
  options: readonly { value: string; label: string }[];
};

// 처음에는 아무것도 고르지 않은 상태다. required면 골라야 보낼 수 있다.
export function SelectField({ label, options, ...rest }: Props) {
  const id = useId();
  return (
    <div className="flex min-w-0 flex-col gap-2">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      <select
        id={id}
        defaultValue=""
        className="min-h-12 w-full border border-gray-200 bg-white px-3 text-base"
        {...rest}
      >
        <option value="" disabled>
          선택해 주세요
        </option>
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </div>
  );
}
