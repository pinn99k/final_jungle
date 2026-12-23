import type { ReactNode } from "react";

type Props = { id: string; label: string; children: ReactNode };

export function Field({ id, label, children }: Props) {
  return (
    <div className="flex min-w-0 flex-col gap-2">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      {children}
    </div>
  );
}
