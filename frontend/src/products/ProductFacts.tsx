import { basicFacts, type BasicFacts } from "./productCopy";

type Props = {
  product: BasicFacts;
  /** 파는 기업. 다른 곳에 이미 적었으면 뺀다. */
  seller?: string;
  className?: string;
};

/** 소재, 관리 방법, 사이즈표. 기업이 적지 않은 것은 칸째 뺀다. */
export function ProductFacts({ product, seller, className }: Props) {
  const facts = basicFacts(product, seller);
  if (facts.length === 0) return null;

  return (
    <dl className={`grid grid-cols-[auto_1fr] ${className ?? ""}`}>
      {facts.map(([label, value]) => (
        <div key={label} className="contents">
          <dt className="text-gray-500">{label}</dt>
          <dd className="wrap-anywhere whitespace-pre-line">{value}</dd>
        </div>
      ))}
    </dl>
  );
}
