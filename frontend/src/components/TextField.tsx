import { type ComponentProps, useId } from "react";

type Props = ComponentProps<"input"> & { label: string; error?: string };

export function TextField({ label, error, ...rest }: Props) {
  const id = useId();
  return (
    <div className="flex flex-col gap-2">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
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
    </div>
  );
}
