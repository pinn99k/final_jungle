import type { ComponentProps } from "react";
import { Link } from "react-router";

const base = "min-h-11 px-5 text-[15px] font-bold";

const styles = {
  primary: "bg-brand-600 text-white",
  secondary: "border border-gray-900 bg-white text-gray-900",
  danger: "bg-danger text-white",
};

type Variant = { variant?: keyof typeof styles };

export function Button({
  variant = "primary",
  className = "",
  ...rest
}: ComponentProps<"button"> & Variant) {
  return (
    <button
      type="button"
      className={`${base} disabled:opacity-40 ${styles[variant]} ${className}`}
      {...rest}
    />
  );
}

/** 누르면 다른 화면으로 가는 버튼 */
export function LinkButton({
  variant = "primary",
  className = "",
  ...rest
}: ComponentProps<typeof Link> & Variant) {
  return (
    <Link
      className={`flex items-center justify-center ${base} ${styles[variant]} ${className}`}
      {...rest}
    />
  );
}
