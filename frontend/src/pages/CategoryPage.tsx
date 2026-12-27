import { useQuery } from "@tanstack/react-query";
import { Link, useParams, useSearchParams } from "react-router";
import { productKindsQuery } from "../api/queries";
import { LiveCard } from "../broadcast/LiveCard";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { CATEGORIES, categoryPath } from "../products/categories";
import { ChoiceChips } from "../products/ChoiceChips";
import { ProductList } from "../products/ProductList";
import { CARD_GRID, FOCUS, Missing, Notice } from "../ui/parts";

/** 카테고리의 상품과 방송을 모아 본다. 고른 것은 모두 주소에 담아, 상품을 보고 뒤로 와도 그대로 있다. */
export function CategoryPage() {
  const { name: category = null } = useParams();
  const [params] = useSearchParams();
  const kindId = Number(params.get("kind")) || null;
  const showsLive = params.get("tab") === "live";
  const { data: kinds } = useQuery(productKindsQuery);

  if (category !== null && !CATEGORIES.some(([name]) => name === category)) {
    return <Missing>없는 카테고리예요.</Missing>;
  }
  const inside = kinds?.filter((kind) => kind.category === category) ?? [];
  const kind = inside.find(({ id }) => id === kindId);

  return (
    <>
      <h1 className="text-heading-24 font-bold md:text-heading-28">
        {category ?? "전체 상품"}
      </h1>
      <div className="mt-3">
        {category === null ? (
          <ChoiceChips
            label="카테고리"
            choices={[null, ...CATEGORIES.map(([name]) => name)].map(
              (name) => ({
                name: name ?? "전체",
                to: categoryPath(name, null, showsLive),
                isCurrent: name === null,
              }),
            )}
          />
        ) : (
          <ChoiceChips
            key={category}
            label="종류"
            replace
            choices={[{ id: null, name: "전체" }, ...inside].map(
              ({ id, name }) => ({
                name,
                to: categoryPath(category, id, showsLive),
                isCurrent: id === kindId,
              }),
            )}
          />
        )}
      </div>
      <Tabs
        category={category}
        kindId={kindId}
        title={kind?.name ?? category}
        showsLive={showsLive}
      />
    </>
  );
}

const TAB = `-mb-px flex min-h-12 items-center gap-1.5 border-b-2 border-transparent px-1 text-title-16 text-gray-500 hover:text-gray-900 aria-[current]:border-gray-900 aria-[current]:font-bold aria-[current]:text-gray-900 ${FOCUS}`;

function Tabs({
  category,
  kindId,
  title,
  showsLive,
}: {
  category: string | null;
  kindId: number | null;
  /** 고른 것의 이름. 전체를 보고 있으면 null. */
  title: string | null;
  showsLive: boolean;
}) {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();
  const live = broadcasts?.filter(
    ({ categories, kindIds }) =>
      (category === null || categories.includes(category)) &&
      (kindId === null || kindIds.includes(kindId)),
  );

  return (
    <>
      <div className="mt-4 mb-6 flex gap-6 border-b border-gray-200">
        <Link
          to={categoryPath(category, kindId)}
          replace
          aria-current={showsLive ? undefined : "true"}
          className={TAB}
        >
          상품
        </Link>
        <Link
          to={categoryPath(category, kindId, true)}
          replace
          aria-current={showsLive ? "true" : undefined}
          className={TAB}
        >
          방송 중
          {live && (
            <span className="text-brand-600 tabular-nums">{live.length}</span>
          )}
        </Link>
      </div>
      {!showsLive ? (
        <ProductList
          filter={{ category, kindId }}
          empty={
            title === null
              ? "아직 올라온 상품이 없어요."
              : `'${title}' 상품이 아직 없어요.`
          }
        />
      ) : live && live.length > 0 ? (
        <ul className={CARD_GRID}>
          {live.map((broadcast) => (
            <li key={broadcast.id}>
              <LiveCard broadcast={broadcast} />
            </li>
          ))}
        </ul>
      ) : live ? (
        <Notice>
          {title === null
            ? "지금 방송 중인 방송이 없어요."
            : `지금 '${title}' 방송이 없어요.`}
        </Notice>
      ) : error ? (
        <Notice onRetry={refetch}>{error.message}</Notice>
      ) : (
        <Notice>불러오는 중</Notice>
      )}
    </>
  );
}
