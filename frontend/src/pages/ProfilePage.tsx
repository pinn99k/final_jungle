import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useEffect } from "react";
import { profileCheckQuery, profileQuery } from "../api/queries";
import { Link, useSearchParams } from "react-router";
import presenter from "../broadcast/presenter.webp";
import storefront from "../broadcast/salgu.webp";
import { ChannelFeature } from "../broadcast/ChannelFeature";
import { ReplayItems, ReplayList } from "../broadcast/ReplayList";
import { ProductCard } from "../products/ProductCard";
import { Button, CARD_GRID, FOCUS, Missing, Notice } from "../ui/parts";

export function ProfilePage({ id }: { id: number }) {
  const {
    data,
    dataUpdatedAt,
    error,
    refetch,
    hasNextPage,
    isFetching,
    isFetchingNextPage,
    fetchNextPage,
    isFetchNextPageError,
  } = useInfiniteQuery(profileQuery(id));
  const expanded = !!data && data.pages.length > 1;
  const check = useQuery(profileCheckQuery(id, expanded));
  // 더 보기나 수동 새로고침보다 오래된 확인 결과는 무시한다.
  const updated =
    expanded &&
    check.dataUpdatedAt > dataUpdatedAt &&
    JSON.stringify(check.data) !== JSON.stringify(data.pages[0]);
  const [params] = useSearchParams();
  const profile = data?.pages.at(-1);
  // 다음 페이지를 받는 사이 방송이 삭제되면 앞 페이지의 상품도 공개 대상이 달라진다.
  const changed =
    profile &&
    data?.pages.some(
      ({ broadcasts }) =>
        broadcasts.length !== profile.broadcasts.length ||
        broadcasts.some(
          (show, i) =>
            show.id !== profile.broadcasts[i].id ||
            show.endedAt !== profile.broadcasts[i].endedAt,
        ),
    );
  useEffect(() => {
    if (changed || updated) void refetch({ cancelRefetch: false });
  }, [changed, updated, check.dataUpdatedAt, refetch]);
  if (
    error?.code === "NOT_FOUND" ||
    (expanded && check.error?.code === "NOT_FOUND")
  )
    return <Missing>지금 볼 수 있는 프로필이 없어요.</Missing>;
  if (!profile || !data || changed || (updated && error))
    return error ? (
      <Notice onRetry={refetch}>{error.message}</Notice>
    ) : (
      <Notice>프로필 불러오는 중</Notice>
    );
  const { broadcasts, nickname, role } = profile;
  const seller = role === "COMPANY";
  const products = data.pages.flatMap((page) => page.products);
  const tab = params.get("tab");
  const home = tab !== "replays" && tab !== "products";
  const [featured, ...others] = broadcasts;
  const replays = broadcasts.filter((show) => show.endedAt);
  const productTitle = seller ? "판매 상품" : "소개한 상품";
  const tabs = [
    { label: "홈", to: `/profiles/${id}`, current: home },
    { label: "다시보기", to: "?tab=replays", current: tab === "replays" },
    { label: productTitle, to: "?tab=products", current: tab === "products" },
  ];
  return (
    <article className="min-w-0">
      <header className="flex items-center gap-4 pb-4 md:gap-5 md:pb-6">
        <span
          aria-hidden
          className="grid size-17 shrink-0 place-items-center overflow-hidden rounded-full bg-brand-50 ring-1 ring-gray-900/5 md:size-23"
        >
          <img
            alt=""
            src={seller ? storefront : presenter}
            className={seller ? "w-full scale-125" : "w-full scale-110"}
          />
        </span>
        <div className="min-w-0">
          <h1 className="text-heading-24 font-extrabold wrap-anywhere md:text-heading-28">
            {nickname}
          </h1>
          <p className="mt-1 text-body-14 font-semibold text-gray-500 md:text-body-15">
            {seller ? "판매자" : "쇼호스트"}
          </p>
        </div>
      </header>
      <nav
        aria-label="프로필 메뉴"
        className="mb-5 flex gap-6 border-b border-gray-200 md:mb-6 md:gap-8"
      >
        {tabs.map(({ label, to, current }) => (
          <Link
            key={to}
            to={to}
            preventScrollReset
            aria-current={current ? "page" : undefined}
            className={`flex min-h-12 min-w-11 items-center justify-center gap-1.5 border-b-3 border-transparent text-body-15 font-bold text-gray-500 hover:text-gray-900 aria-[current=page]:border-apricot aria-[current=page]:text-gray-900 sm:text-title-16 ${FOCUS}`}
          >
            {label}
          </Link>
        ))}
      </nav>
      {home &&
        (featured ? (
          <>
            <ChannelFeature show={featured} seller={seller} />
            {others.length > 0 && (
              <ReplayList
                shows={others}
                profileId={id}
                heading={
                  others.some((show) => !show.endedAt)
                    ? "다른 방송"
                    : "지난 방송"
                }
              />
            )}
          </>
        ) : (
          <p className="py-4 text-body-15 text-gray-500">
            지금 볼 수 있는 방송이 없어요.
          </p>
        ))}
      {tab === "replays" &&
        (replays.length > 0 ? (
          <ul
            aria-label="방송 다시보기"
            className="grid gap-x-5 gap-y-6 sm:grid-cols-2 md:grid-cols-3 xl:grid-cols-4"
          >
            <ReplayItems shows={replays} profileId={id} />
          </ul>
        ) : (
          <p
            role="status"
            className="py-10 text-center text-body-15 text-gray-500"
          >
            지금 볼 수 있는 다시보기가 없어요.
          </p>
        ))}
      {tab !== "replays" && (
        <section
          className={home ? "mt-8 md:mt-10" : undefined}
          aria-labelledby="profile-products"
        >
          <h2
            id="profile-products"
            className={
              home
                ? "mb-4 text-heading-20 font-extrabold sm:text-heading-24 md:text-heading-28"
                : "sr-only"
            }
          >
            {productTitle}
          </h2>
          {products.length ? (
            <ul className={CARD_GRID}>
              {products.map((product) => (
                <li className="min-w-0" key={product.id}>
                  <ProductCard
                    product={product}
                    seller={product.companyNickname}
                    to={`/products/${product.id}`}
                  />
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-body-15 text-gray-500">
              {seller
                ? "아직 판매 상품이 없어요."
                : "공개 방송에서 소개한 상품이 아직 없어요."}
            </p>
          )}
          {hasNextPage && (
            <div className="mt-6 text-center">
              <Button
                tone="plain"
                disabled={isFetching}
                onClick={() => void fetchNextPage()}
              >
                {isFetchNextPageError
                  ? "상품 다시 불러오기"
                  : isFetchingNextPage
                    ? "불러오는 중"
                    : "상품 더 보기"}
              </Button>
            </div>
          )}
        </section>
      )}
    </article>
  );
}
