import { type ReactNode, useId } from "react";
import { comma } from "../ui/format";

type Tab<Name extends string> = {
  name: Name;
  label: string;
  count?: number;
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
  const id = useId();
  return (
    <div className="flex h-full flex-col">
      <div
        role="tablist"
        aria-label="방송"
        className="flex shrink-0 border-b border-gray-200"
      >
        {tabs.map(({ name, label, count }, index) => (
          <button
            key={name}
            id={`${id}-tab-${name}`}
            role="tab"
            type="button"
            aria-selected={name === selected}
            aria-controls={`${id}-panel-${name}`}
            tabIndex={name === selected ? 0 : -1}
            onClick={() => onSelect(name)}
            onKeyDown={(event) => {
              const target = {
                ArrowLeft: (index + tabs.length - 1) % tabs.length,
                ArrowRight: (index + 1) % tabs.length,
                Home: 0,
                End: tabs.length - 1,
              }[event.key];
              if (target === undefined) return;
              event.preventDefault();
              const next = tabs[target].name;
              onSelect(next);
              document.getElementById(`${id}-tab-${next}`)?.focus();
            }}
            className={`flex min-h-11 flex-1 items-center justify-center gap-2 border-b-2 text-body-15 font-bold motion-safe:transition-colors focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900 lg:min-h-13 lg:text-title-16 ${name === selected ? "border-brand-600 bg-brand-50/50 font-extrabold text-brand-600" : "border-transparent text-gray-500 hover:text-brand-600 hover:bg-gray-50"}`}
          >
            {label}
            {count !== undefined && (
              <span
                className={`min-w-5 rounded-md px-1.5 text-caption-12 leading-5 font-extrabold tabular-nums ${name === selected ? "bg-brand-600 text-white" : "bg-gray-100"}`}
              >
                {comma(count)}
              </span>
            )}
          </button>
        ))}
      </div>
      <div className="relative min-h-0 flex-1">
        {tabs.map(({ name, children }) => (
          <div
            key={name}
            id={`${id}-panel-${name}`}
            role="tabpanel"
            aria-labelledby={`${id}-tab-${name}`}
            className={`absolute inset-0 overflow-y-auto focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 ${name === selected ? "" : "invisible"}`}
          >
            {children}
          </div>
        ))}
      </div>
    </div>
  );
}
