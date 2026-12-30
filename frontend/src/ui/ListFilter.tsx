import type { ReactNode } from "react";
import { useSearchParams } from "react-router";
import { comma } from "./format";
import { FOCUS, Notice } from "./parts";

type Props<T> = {
  items: T[];
  label: string;
  filters: { key: string; name: string; accepts: (item: T) => boolean }[];
  children: (visible: T[]) => ReactNode;
};

/** 한 번에 내려오는 내 목록에만 쓴다. 상세에서 뒤로 오면 골랐던 목록으로 돌아온다. */
export function ListFilter<T>({ items, filters, label, children }: Props<T>) {
  const [params, setParams] = useSearchParams();
  const groups = [
    { key: "", name: "전체", list: items },
    ...filters.map(({ key, name, accepts }) => ({
      key,
      name,
      list: items.filter(accepts),
    })),
  ];
  const selected =
    groups.find(({ key }) => key === params.get("view")) ?? groups[0];
  return (
    <>
      <div role="group" aria-label={label} className="list-filter">
        {groups.map(({ key, name, list }) => (
          <button
            type="button"
            className={FOCUS}
            key={key}
            aria-pressed={selected.key === key}
            onClick={() => {
              const next = new URLSearchParams(params);
              if (key) next.set("view", key);
              else next.delete("view");
              setParams(next, { replace: true, preventScrollReset: true });
            }}
          >
            {name} <span>{comma(list.length)}</span>
          </button>
        ))}
      </div>
      {selected.list.length ? (
        children(selected.list)
      ) : (
        <Notice>이 조건에 맞는 항목이 없어요.</Notice>
      )}
    </>
  );
}
