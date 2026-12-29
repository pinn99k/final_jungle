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
      <div className="flex shrink-0 border-b border-gray-200">
        {tabs.map(({ name, label }) => (
          <button
            key={name}
            type="button"
            aria-pressed={name === selected}
            onClick={() => onSelect(name)}
            className={`min-h-12 flex-1 border-b-2 text-body-15 motion-safe:transition-colors focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900 ${name === selected ? "border-brand-600 font-extrabold text-brand-600" : "border-transparent text-gray-500 hover:text-brand-600 hover:bg-brand-50"}`}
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
