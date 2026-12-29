import type { Fact } from "../api/products";
import { FOCUS } from "../ui/parts";

type Props = {
  facts: Fact[];
  /** 이 이름의 줄로 바로 가고 초점도 옮길 수 있게 붙이는 id. */
  anchor?: { label: string; id: string };
};

/** 상품 정보를 이름과 값으로 나눠 한 줄씩 보인다. */
export function FactTable({ facts, anchor }: Props) {
  return (
    <dl className="overflow-hidden rounded-xl bg-gray-50 text-body-15 leading-normal">
      {facts.map(({ label, value }, index) => (
        <div
          key={index}
          {...(label === anchor?.label && { id: anchor.id, tabIndex: -1 })}
          className={`grid grid-cols-[minmax(0,32%)_minmax(0,1fr)] md:grid-cols-[8rem_minmax(0,1fr)] gap-3 border-b border-gray-200 px-4 py-3.5 last:border-0 focus-visible:-outline-offset-2! ${FOCUS}`}
        >
          <dt className="font-bold break-keep wrap-anywhere text-brand-600">
            {label}
          </dt>
          {/* 치수처럼 크기마다 줄을 바꿔 적은 것이 있다. */}
          <dd className="break-keep wrap-anywhere whitespace-pre-line">
            {value}
          </dd>
        </div>
      ))}
    </dl>
  );
}
