import { type ComponentProps, useId } from "react";
import { Field } from "./Field";

type Props = ComponentProps<"input"> & { label: string; error?: string };

export function TextField({ label, error, ...rest }: Props) {
  const id = useId();
  return (
    <Field id={id} label={label}>
      <input
        id={id}
        aria-invalid={error !== undefined}
        aria-describedby={error ? `${id}-error` : undefined}
        className={`min-h-12 border bg-white px-4 text-base ${error ? "border-danger" : "border-gray-200"}`}
        {...rest}
      />
      {error && (
        <p id={`${id}-error`} className="text-[13px] text-danger">
          {error}
        </p>
      )}
    </Field>
  );
}
