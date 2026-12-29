import { useQuery } from "@tanstack/react-query";
import { useParams, useSearchParams } from "react-router";
import { productKindsQuery } from "../api/queries";
import { LiveRow } from "../broadcast/LiveRow";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { CATEGORIES, categoryPath } from "../products/categories";
import { ChoiceChips } from "../products/ChoiceChips";
import all from "../products/pictures/all.webp";
import { ProductList } from "../products/ProductList";
import { Missing, Notice } from "../ui/parts";

/** 카테고리의 방송 한 줄과 상품. 고른 것은 모두 주소에 담아, 상품을 보고 뒤로 와도 그대로 있다. */
export function CategoryPage() {
  const { name: category = null } = useParams();
  const [params] = useSearchParams();
  const kindId = Number(params.get("kind")) || null;
  const { data: kinds } = useQuery(productKindsQuery);

  const picture = CATEGORIES.find(([name]) => name === category)?.[1];
  if (category !== null && !picture) {
    return <Missing>없는 카테고리예요.</Missing>;
  }
  const inside = kinds?.filter((kind) => kind.category === category) ?? [];
  const kind = inside.find(({ id }) => id === kindId);

  return (
    <>
      <h1 className="flex items-center gap-3 text-heading-24 font-extrabold md:text-heading-28">
        <img src={picture ?? all} alt="" className="size-12 md:size-14" />
        {category ?? "전체 상품"}
      </h1>
      <div className="mt-3">
        {category === null ? (
          <ChoiceChips
            label="카테고리"
            choices={[null, ...CATEGORIES.map(([name]) => name)].map(
              (name) => ({
                name: name ?? "전체",
                to: categoryPath(name),
                isCurrent: name === null,
              }),
            )}
          />
        ) : (
          <ChoiceChips
            key={category}
            label="종류"
            inPlace
            choices={[{ id: null, name: "전체" }, ...inside].map(
              ({ id, name }) => ({
                name,
                to: categoryPath(category, id),
                isCurrent: id === kindId,
              }),
            )}
          />
        )}
      </div>
      <LiveAndProducts
        category={category}
        kindId={kindId}
        title={kind?.name ?? category}
      />
    </>
  );
}

function LiveAndProducts({
  category,
  kindId,
  title,
}: {
  category: string | null;
  kindId: number | null;
  /** 고른 것의 이름. 전체를 보고 있으면 null. */
  title: string | null;
}) {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();
  const live = broadcasts?.filter(
    ({ categories, kindIds }) =>
      (category === null || categories.includes(category)) &&
      (kindId === null || kindIds.includes(kindId)),
  );
  // 방송이 있는지 알기 전에 상품을 보이면, 방송 줄이 끼어들 때 상품이 아래로 밀린다.
  const isWaiting = !live && !error;

  return (
    <>
      {isWaiting && <Notice>불러오는 중</Notice>}
      {!live && error && <Notice onRetry={refetch}>{error.message}</Notice>}
      {live && live.length > 0 && <LiveRow broadcasts={live} />}
      <section
        aria-labelledby="category-products"
        hidden={isWaiting}
        className="mt-6 md:mt-8"
      >
        <h2
          id="category-products"
          className={
            live && live.length > 0
              ? "mb-3 text-heading-20 font-bold"
              : "sr-only"
          }
        >
          상품
        </h2>
        <ProductList
          filter={{ category, kindId }}
          empty={
            title === null
              ? "아직 올라온 상품이 없어요."
              : `'${title}' 상품이 아직 없어요.`
          }
        />
      </section>
    </>
  );
}
