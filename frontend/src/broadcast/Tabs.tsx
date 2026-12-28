import type { ReactNode } from "react";

type Tab<Name extends string> = {
  name: Name;
  label: string;
  children: ReactNode;
};

type Props<Name extends string> = {
  tabs: Tab<Name>[];
  selected: Name;
  onSelect: (name: Name) => void;
};

/**
 * 채팅과 상품을 한 자리에서 번갈아 본다. 가린 칸도 자리를 지키게 겹쳐 둔다. 지우거나 접으면 채팅을 보던 곳과 쓰던
 * 글을 잃는다.
 */
export function Tabs<Name extends string>({
  tabs,
  selected,
  onSelect,
}: Props<Name>) {
  return (
    <div className="flex h-full flex-col">
      <div className="flex shrink-0 gap-5 border-b border-dark-line px-4">
        {tabs.map(({ name, label }) => (
          <button
            key={name}
            type="button"
            aria-pressed={name === selected}
            onClick={() => onSelect(name)}
            className={`-mb-px min-h-12 min-w-11 border-b-2 text-body-15 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-dark-text ${name === selected ? "border-dark-text font-bold" : "border-transparent text-dark-muted"}`}
          >
            {label}
          </button>
        ))}
      </div>
      <div className="relative min-h-0 flex-1">
        {tabs.map(({ name, children }) => (
          <div
            key={name}
            className={`absolute inset-0 overflow-y-auto ${name === selected ? "" : "invisible"}`}
          >
            {children}
          </div>
        ))}
      </div>
    </div>
  );
}
