import { type ReactNode, useId } from "react";
import { comma } from "../ui/format";

type Tab<Name extends string> = {
  name: Name;
  label: string;
  icon: ReactNode;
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
        className="broadcast-tabs relative flex shrink-0 border-b border-gray-200"
      >
        {tabs.map(({ name, label, count, icon }, index) => (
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
            className={`flex min-h-11 flex-1 items-center justify-center gap-1.5 whitespace-nowrap text-body-15 font-bold motion-safe:transition-colors focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900 lg:min-h-13 lg:text-title-16 ${name === selected ? "font-extrabold text-brand-600" : "text-gray-500 hover:text-gray-900 hover:bg-gray-50"}`}
          >
            {icon}
            {label}
            {count !== undefined && (
              <span className="text-caption-13 font-bold tabular-nums">
                {comma(count)}
              </span>
            )}
          </button>
        ))}
        <span
          aria-hidden="true"
          className="pointer-events-none absolute -bottom-px left-0 flex justify-center motion-safe:transition-transform motion-safe:duration-150 motion-safe:ease-out"
          style={{
            width: `${100 / tabs.length}%`,
            transform: `translateX(${100 * tabs.findIndex(({ name }) => name === selected)}%)`,
          }}
        >
          <span className="h-[3px] w-[72%] rounded-t-full bg-brand-600" />
        </span>
      </div>
      <div className="relative min-h-0 flex-1">
        {tabs.map(({ name, children }) => (
          <div
            key={name}
            id={`${id}-panel-${name}`}
            role="tabpanel"
            aria-labelledby={`${id}-tab-${name}`}
            className={`absolute inset-0 overflow-y-auto overscroll-contain focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 ${name === selected ? "" : "invisible"}`}
          >
            {children}
          </div>
        ))}
      </div>
    </div>
  );
}
