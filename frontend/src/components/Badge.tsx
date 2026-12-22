import type { ReactNode } from "react";

const tones = {
  active: "bg-brand-50 text-brand-600",
  muted: "bg-gray-100 text-gray-500",
};

type Props = { tone?: keyof typeof tones; children: ReactNode };

export function Badge({ tone = "active", children }: Props) {
  return (
    <span
      className={`inline-block shrink-0 rounded-[2px] px-2 py-0.5 text-xs font-bold ${tones[tone]}`}
    >
      {children}
    </span>
  );
}
