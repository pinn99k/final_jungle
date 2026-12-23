import { type ComponentProps, useId } from "react";
import { Field } from "./Field";

type Props = ComponentProps<"select"> & {
  label: string;
  options: readonly { value: string; label: string }[];
};

// 빈 값으로 시작해야 고르지 않고 보내는 것을 required가 막는다.
export function SelectField({ label, options, ...rest }: Props) {
  const id = useId();
  return (
    <Field id={id} label={label}>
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
    </Field>
  );
}
