import { type ReactNode, useEffect, useRef } from "react";
import { allowsMotion } from "./feedback";
export function ChangeSignal({
  value,
  children,
  className = "",
}: {
  value: string | number;
  children: ReactNode;
  className?: string;
}) {
  const el = useRef<HTMLSpanElement>(null);
  const last = useRef(value);
  useEffect(() => {
    if (last.current === value) return;
    last.current = value;
    if (!allowsMotion()) return;
    const motion = el.current?.animate?.(
      [
        {
          opacity: 0.5,
          transform: "translateY(3px)",
          color: "var(--color-brand-600)",
        },
        { opacity: 1, transform: "translateY(0)" },
      ],
      { duration: 220, easing: "ease-out" },
    );
    return () => motion?.cancel();
  }, [value]);
  return (
    <span ref={el} className={"inline-block tabular-nums " + className}>
      {children}
    </span>
  );
}
