import { type ComponentProps, useId } from "react";
import { Field } from "./Field";

type Props = ComponentProps<"textarea"> & { label: string };

export function TextAreaField({ label, ...rest }: Props) {
  const id = useId();
  return (
    <Field id={id} label={label}>
      <textarea
        id={id}
        rows={4}
        className="border border-gray-200 bg-white p-4 text-base"
        {...rest}
      />
    </Field>
  );
}
