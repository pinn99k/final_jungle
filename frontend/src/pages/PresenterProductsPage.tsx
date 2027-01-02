import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { won } from "../ui/format";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";
import { PresenterPage } from "./PresenterPage";

const LIMIT = 50;

export function PresenterProductsPage() {
  const [picked, setPicked] = useState<number[]>([]);
  const [index, setIndex] = useState<number>();
  const [attempt, setAttempt] = useState(0);

  if (index !== undefined) {
    const id = picked[index];
    return (
      <PresenterPage
        key={`${id}-${attempt}`}
        id={id}
        group={{
          ids: picked,
          index,
          onAdvance: () => setIndex(index + 1),
          onChange: () => setIndex(undefined),
          onRetry: () => setAttempt((n) => n + 1),
        }}
      />
    );
  }
  return (
    <CompanyOnly>
      <PageTitle action={<LinkButton to="/studio">내 방송</LinkButton>}>
        AI 방송하기
      </PageTitle>
      <Products
        picked={picked}
        onPick={setPicked}
        onStart={() => setIndex(0)}
      />
    </CompanyOnly>
  );
}

function Products({
  picked,
  onPick,
  onStart,
}: {
  picked: number[];
  onPick: (ids: number[]) => void;
  onStart: () => void;
}) {
  const mine = useQuery(myProductsQuery);
  if (!mine.isFetchedAfterMount) return <Notice>내 상품을 불러오는 중</Notice>;
  if (!mine.data || mine.isError)
    return (
      <Notice onRetry={() => void mine.refetch()}>
        내 상품을 불러오지 못했어요.
      </Notice>
    );
  const products = mine.data;
  if (!products.length)
    return (
      <Notice action={<LinkButton to="/products">내 상품으로</LinkButton>}>
        방송할 수 있는 공개 상품이 없어요. 상품 등록과 검수 상태를 확인해
        주세요.
      </Notice>
    );
  const missing = picked.some((id) => !products.some((p) => p.id === id));
  return (
    <>
      <h2 className="text-heading-20 font-extrabold">
        방송할 상품을 골라 주세요
      </h2>
      <p className="mt-1 mb-5 text-body-14 text-gray-500 break-keep">
        여러 상품을 골라 방송을 예약할 수 있어요. 재고가 있는 상품 하나만 고르면
        PC에서 바로 방송할 수도 있어요.
      </p>
      <ul className="grid grid-cols-2 gap-x-4 gap-y-6 md:grid-cols-3 lg:grid-cols-4">
        {products.map((p) => {
          const selected = picked.includes(p.id);
          return (
            <li key={p.id}>
              <button
                type="button"
                aria-pressed={selected}
                disabled={!selected && picked.length >= LIMIT}
                className={`group block w-full rounded-xl text-left disabled:opacity-60 ${FOCUS}`}
                onClick={() =>
                  onPick(
                    selected
                      ? picked.filter((id) => id !== p.id)
                      : [...picked, p.id],
                  )
                }
              >
                <span className="relative block">
                  <img
                    src={p.imageUrl}
                    alt=""
                    loading="lazy"
                    className="aspect-square w-full rounded-xl bg-gray-50 object-contain group-aria-pressed:ring-2 group-aria-pressed:ring-brand-600"
                  />
                  <span
                    aria-hidden="true"
                    className="absolute top-2 right-2 grid size-7 place-items-center rounded-full border border-gray-300 bg-white text-body-14 font-bold group-aria-pressed:border-action group-aria-pressed:bg-action group-aria-pressed:text-action-ink"
                  >
                    {selected ? "✓" : "+"}
                  </span>
                </span>
                <span className="mt-3 block text-body-15 font-bold wrap-anywhere group-hover:underline">
                  {p.name}
                </span>
                <span className="block font-extrabold tabular-nums">
                  {won(p.price)}
                </span>
                <span className="mt-1 block text-caption-13 text-gray-500">
                  {p.stock > 0
                    ? `재고 ${p.stock.toLocaleString("ko-KR")}개`
                    : "품절 · 예약만 가능"}{" "}
                  · {p.modelUrl ? "3D 등록됨" : "사진 등록됨"}
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      <div className="sticky bottom-0 mt-6 flex flex-wrap items-center justify-between gap-3 border-t border-gray-200 bg-white py-3">
        {missing ? (
          <>
            <p role="alert" className="text-body-14 text-danger">
              공개 상태가 바뀐 상품이 있어요.
            </p>
            <Button
              tone="plain"
              onClick={() =>
                onPick(picked.filter((id) => products.some((p) => p.id === id)))
              }
            >
              해당 상품 빼기
            </Button>
          </>
        ) : (
          <>
            <p role="status" className="text-body-14 font-bold tabular-nums">
              {picked.length} / {LIMIT}개 선택
            </p>
            <Button disabled={!picked.length} onClick={onStart}>
              상품 확인하기
            </Button>
          </>
        )}
      </div>
    </>
  );
}
