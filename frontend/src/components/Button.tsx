import type { ComponentProps } from "react";

const styles = {
  primary: "bg-brand-600 text-white",
  secondary: "border border-gray-900 bg-white text-gray-900",
};

type Props = ComponentProps<"button"> & { variant?: keyof typeof styles };

export function Button({
  variant = "primary",
  className = "",
  ...rest
}: Props) {
  return (
    <button
      type="button"
      className={`min-h-11 px-5 text-[15px] font-bold disabled:opacity-40 ${styles[variant]} ${className}`}
      {...rest}
    />
  );
}
