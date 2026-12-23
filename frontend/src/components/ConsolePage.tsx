import type { ReactNode } from "react";

type Props = {
  title: string;
  description?: string;
  action?: ReactNode;
  children: ReactNode;
};

export function ConsolePage({ title, description, action, children }: Props) {
  return (
    <>
      <header className="flex min-h-16 flex-wrap items-center justify-between gap-x-4 gap-y-2 border-b border-gray-200 px-4 py-3 lg:px-8">
        <div className="flex min-w-0 flex-col gap-1">
          <h1 className="text-xl font-bold">{title}</h1>
          {description && (
            <p className="text-[13px] text-gray-500">{description}</p>
          )}
        </div>
        {action}
      </header>
      <div className="flex flex-col gap-6 p-4 lg:p-8">{children}</div>
    </>
  );
}
