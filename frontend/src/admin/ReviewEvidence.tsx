import { useState, type ReactNode } from "react";
import { type ReviewDetails } from "../api/products";
import { FactTable } from "../products/FactTable";
import { optionName } from "../products/optionChoice";
import { won } from "../ui/format";
import { Notice } from "../ui/parts";

export function ReviewEvidence({
  p,
  name,
  photoBase,
  children,
}: {
  p: ReviewDetails;
  name: string;
  photoBase: string;
  children?: (ready: boolean) => ReactNode;
}) {
  const [loaded, setLoaded] = useState<Set<number>>(new Set());
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const ready = loaded.size === p.photoCount && !failed;
  const { origin, features, notices } = p.facts;
  return (
    <>
      <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <div className="grid gap-3">
          <h3 className="text-body-15 font-bold">상품 사진 {p.photoCount}장</h3>
          <div className="grid grid-cols-2 gap-2">
            {Array.from({ length: p.photoCount }, (_, i) => (
              <img
                key={i + "-" + attempt}
                src={p.photoUrls?.[i] || `${photoBase}/images/${i}`}
                alt={`${name} 사진 ${i + 1}`}
                className="aspect-square w-full rounded-lg bg-gray-100 object-contain first:col-span-2"
                onLoad={() => setLoaded((prev) => new Set(prev).add(i))}
                onError={() => setFailed(true)}
              />
            ))}
          </div>
          {failed && (
            <Notice
              onRetry={() => {
                setLoaded(new Set());
                setFailed(false);
                setAttempt((n) => n + 1);
              }}
            >
              사진을 불러오지 못했어요. 사진을 확인한 뒤 승인해 주세요.
            </Notice>
          )}
        </div>
        <FactTable
          facts={[
            { label: "상품 종류", value: p.kind ?? "목록에 없음" },
            { label: "판매 가격", value: won(p.price) },
            {
              label: "옵션과 재고",
              value: p.options
                .map((o) => `${optionName(o) ?? "기본"} · ${o.stock}개`)
                .join("\n"),
            },
            { label: "설명", value: p.description ?? "없음" },
            { label: "태그", value: p.tags.join(", ") || "없음" },
            ...(origin?.value
              ? [{ label: origin.label, value: origin.value }]
              : []),
            ...features,
            ...notices,
          ]}
        />
      </div>
      {children?.(ready)}
    </>
  );
}
