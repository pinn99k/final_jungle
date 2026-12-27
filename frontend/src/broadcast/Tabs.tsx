import type { ReactNode } from "react";

type Tab<Name extends string> = {
  name: Name;
  label: string;
  children: ReactNode;
  /** 넓은 화면에서 펼칠 때 바깥 격자의 어디에 놓을지. */
  wideClassName?: string;
};

type Props<Name extends string> = {
  tabs: Tab<Name>[];
  selected: Name;
  onSelect: (name: Name) => void;
  /** 넓은 화면에서는 탭을 없애고 모두 펼친다. 바깥이 격자여야 한다. */
  openWhenWide?: boolean;
};

/**
 * 채팅과 상품을 한 자리에서 번갈아 본다. 가린 칸도 자리를 지키게 겹쳐 둔다. 지우거나 접으면 채팅을 보던 곳과 쓰던
 * 글을 잃는다.
 */
export function Tabs<Name extends string>({
  tabs,
  selected,
  onSelect,
  openWhenWide = false,
}: Props<Name>) {
  return (
    <div
      className={`flex h-full flex-col ${openWhenWide ? "lg:contents" : ""}`}
    >
      <div
        className={`flex shrink-0 border-b border-dark-line ${openWhenWide ? "lg:hidden" : ""}`}
      >
        {tabs.map(({ name, label }) => (
          <button
            key={name}
            type="button"
            aria-pressed={name === selected}
            onClick={() => onSelect(name)}
            className={`min-h-11 flex-1 border-b-2 text-body-15 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-dark-text ${name === selected ? "border-dark-text font-bold" : "border-transparent text-dark-muted"}`}
          >
            {label}
          </button>
        ))}
      </div>
      <div
        className={`relative min-h-0 flex-1 ${openWhenWide ? "lg:contents" : ""}`}
      >
        {tabs.map(({ name, children, wideClassName }) => (
          <div
            key={name}
            className={`absolute inset-0 overflow-y-auto ${name === selected ? "" : "invisible"} ${openWhenWide ? `lg:visible lg:static lg:min-h-0 ${wideClassName ?? ""}` : ""}`}
          >
            {children}
          </div>
        ))}
      </div>
    </div>
  );
}
