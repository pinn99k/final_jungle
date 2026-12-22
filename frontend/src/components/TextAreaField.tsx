import { type ComponentProps, useId } from "react";

type Props = ComponentProps<"textarea"> & { label: string };

export function TextAreaField({ label, ...rest }: Props) {
  const id = useId();
  return (
    <div className="flex flex-col gap-2">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      <textarea
        id={id}
        rows={4}
        className="border border-gray-200 bg-white p-4 text-base"
        {...rest}
      />
    </div>
  );
}
