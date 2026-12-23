import type { ReactNode } from "react";

type Props = {
  title: string;
  action?: ReactNode;
  empty: string;
  dense?: boolean;
  children: ReactNode[];
};

export function CardGrid({
  title,
  action,
  empty,
  dense = false,
  children,
}: Props) {
  return (
    <section className="flex flex-col gap-4">
      <div className="flex min-h-11 items-center justify-between gap-4">
        <h2 className="text-xl font-bold">{title}</h2>
        {action}
      </div>
      {children.length > 0 ? (
        <div
          className={`grid gap-x-4 gap-y-8 lg:gap-x-6 ${dense ? "grid-cols-3 md:grid-cols-4 lg:grid-cols-6" : "grid-cols-2 md:grid-cols-3 lg:grid-cols-4"}`}
        >
          {children}
        </div>
      ) : (
        <p className="text-sm text-gray-500">{empty}</p>
      )}
    </section>
  );
}
