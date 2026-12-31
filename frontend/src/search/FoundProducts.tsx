import {
  keepPreviousData,
  useInfiniteQuery,
  useQuery,
} from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router";
import { foundBroadcastsQuery, searchQuery } from "../api/queries";
import {
  chooseFound,
  type FoundBroadcast,
  type FoundLive,
  type FoundProduct,
  type Said,
  type SearchResult,
} from "../api/search";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { LiveRow } from "../broadcast/LiveRow";
import { SolidPlay } from "../broadcast/StageParts";
import { Poster } from "../broadcast/Poster";
import { PlayMark, Preview } from "../broadcast/Preview";
import { CategoryRow } from "../products/CategoryRow";
import { FOUND_SORTS, readChoices } from "../products/listChoices";
import { AllPrices, ListTools } from "../products/ListTools";
import { ProductCard } from "../products/ProductCard";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { NextProducts } from "../ui/NextProducts";
import { CARD_GRID, LinkButton, Notice } from "../ui/parts";
import { ToTop } from "../ui/ToTop";
import { FoundBroadcasts } from "./FoundBroadcasts";
import { useOnAir } from "./useOnAir";

/** 찾은 상품. 맞는 방송이 있으면 맨 위에서 크게 틀고, 곧 시작할 방송을 그 아래에 놓는다. */
export function FoundProducts({
  said,
  onlyProducts,
}: {
  said: Said;
  /** 방송은 보여 주지 않는다. */
  onlyProducts: boolean;
}) {
  const [params] = useSearchParams();
  const choices = readChoices(params, FOUND_SORTS);
  const search = useInfiniteQuery({
    ...searchQuery({ ...said, ...choices }),
    // 말을 더하거나 순서를 바꾸는 동안 보던 결과를 남긴다. 아직 찾는 중에 없다고 하지 않게, 빈 결과는 남기지 않는다.
    placeholderData: (before) =>
      before?.pages[0]?.products.length ? before : undefined,
  });
  const { data, error, refetch, isPlaceholderData } = search;
  const shows = useQuery({
    ...foundBroadcastsQuery(said),
    placeholderData: keepPreviousData,
    enabled: !onlyProducts,
  });
  // 방송과 맨 위의 글은 처음 찾은 것을 따른다. 이어서 볼 때 바뀌지 않는다.
  const found = data?.pages[0];
  // dataUpdatedAt은 이어서 볼 때도 바뀌어, 내린 방송이 다시 나온다.
  const isOnAir = useOnAir(found?.foundAt ?? 0);

  // 방송 줄이 뒤늦게 끼어들면 누르려던 상품이 아래로 밀린다. 방송을 읽지 못하면 상품만 보여 준다.
  if (!found || (!onlyProducts && shows.isPending)) {
    return error ? (
      <Notice onRetry={refetch}>{error.message}</Notice>
    ) : (
      <Notice>찾는 중</Notice>
    );
  }
  const isOld = isPlaceholderData || (!onlyProducts && shows.isPlaceholderData);
  const isNone = found.match === "NONE";
  const broadcasts = (!onlyProducts && shows.data) || [];
  const upcoming = broadcasts.filter(({ status }) => status === "SCHEDULED");
  const hasPrice =
    choices.minPrice !== undefined || choices.maxPrice !== undefined;
  const live =
    !onlyProducts && found.live && isOnAir(found.live.broadcastId)
      ? found.live
      : null;
  const choose = (broadcastId: number) =>
    found.id &&
    chooseFound(found.id, broadcastId).catch((failure: Error) =>
      // 기록이 빠질 뿐이라 방송에 들어가는 것을 막지 않는다.
      console.warn("고른 방송을 남기지 못함:", failure.name),
    );

  if (isNone && !hasPrice) {
    // 쇼호스트의 이름으로 찾았는데 방송을 읽지 못했으면, 없는지 아직 모른다.
    if (!onlyProducts && !shows.data && shows.error) {
      return <Notice onRetry={shows.refetch}>{shows.error.message}</Notice>;
    }
    return (
      <NothingFound
        said={said}
        broadcasts={broadcasts}
        caution={found.caution}
        onlyProducts={onlyProducts}
      />
    );
  }
  return (
    <div aria-busy={isOld} className="aria-busy:opacity-50">
      <p role="status" className="search-summary">
        {found.caution && <Caution>{found.caution}</Caution>}
        {!isNone &&
          (onlyProducts
            ? [found.ignored, found.missing].filter(Boolean)
            : messages(found, live !== null, isOnAir)
          ).map((message) => (
            <span key={message} className="block">
              {message}
            </span>
          ))}
      </p>
      {live && <LiveNow live={live} onEnter={choose} />}
      {upcoming.length > 0 && (
        <div className="mb-12">
          <LiveRow title="곧 시작할 방송" broadcasts={upcoming} />
        </div>
      )}
      {isNone && (
        <>
          <ListTools sorts={FOUND_SORTS} />
          <Notice action={<AllPrices />}>이 가격의 상품이 없어요.</Notice>
        </>
      )}
      {groups(data.pages, isOnAir, !choices.sort, onlyProducts).map(
        ({ title, products }, index) => (
          <section key={title} aria-label={title} className="mb-12">
            <h2 className="mb-5 text-heading-20 font-extrabold md:text-heading-24">
              {title}
            </h2>
            {index === 0 && <ListTools sorts={FOUND_SORTS} />}
            <ul className={CARD_GRID}>
              {products.map((product) => (
                <li key={product.id}>
                  <FoundCard
                    product={product}
                    isOnAir={isOnAir}
                    onEnter={choose}
                  />
                </li>
              ))}
            </ul>
          </section>
        ),
      )}
      <NextProducts {...search} />
      <ToTop />
    </div>
  );
}

/** 못 먹는 재료를 말한 손님이 놓치면 안 되는 글이라 다른 안내보다 먼저, 진하게 보인다. */
function Caution({ children }: { children: string }) {
  return (
    <strong className="mb-1 block font-bold text-gray-900">{children}</strong>
  );
}

/** 맞는 상품이 없을 때. 쇼호스트의 이름이나 방송 제목으로 찾은 것이면 그 방송을 보여 준다. */
function NothingFound({
  said,
  broadcasts,
  caution,
  onlyProducts,
}: {
  said: Said;
  broadcasts: FoundBroadcast[];
  caution: string | null;
  onlyProducts: boolean;
}) {
  const message = caution ? (
    <Caution>{caution}</Caution>
  ) : onlyProducts ? (
    said.more.length > 0 ? (
      "검색 결과가 없어요. 더한 말을 지워 보세요."
    ) : (
      "검색 결과가 없어요. 다른 단어로 검색해 보세요."
    )
  ) : said.more.length > 0 ? (
    "검색 결과가 없어요. 더한 말을 지우거나 아래 방송을 둘러보세요."
  ) : (
    "검색 결과가 없어요. 다른 단어로 검색하거나 아래 방송을 둘러보세요."
  );
  if (broadcasts.length > 0) {
    return (
      <>
        {caution && (
          <p className="search-summary" role="status">
            {message}
          </p>
        )}
        <FoundBroadcasts said={said} />
      </>
    );
  }
  return (
    <>
      <p className="search-summary" role="status">
        {message}
      </p>
      {!caution && !onlyProducts && <LiveBroadcasts />}
      <CategoryRow />
    </>
  );
}

/** 맞는 것과 비슷한 것을 섞지 않는다. 비슷한 것은 방송으로 들어갈 수 있는 것을 먼저 보여 준다. 찾는 것과 반대인 상품은 방송 중이어도 맨 뒤에 둔다. */
function groups(
  pages: SearchResult[],
  isOnAir: (id: number) => boolean,
  isBestFirst: boolean,
  onlyProducts: boolean,
) {
  // 보는 사이에 방송이 켜지거나 꺼진 상품은 자리가 바뀌어 다음 묶음에 또 올 수 있다.
  const seen = new Set<number>();
  const products = pages
    .flatMap((page) => page.products)
    .filter(({ id }) => !seen.has(id) && seen.add(id));
  // 이어서 읽은 것까지 올리면 이미 지나온 상품 사이에 끼어든다. 손님이 순서를 골랐거나 상품만 볼 때는 올리지 않는다.
  const onTop = onlyProducts
    ? []
    : pages[0].products.filter(
        (product) =>
          isBestFirst &&
          product.similar &&
          !product.opposite &&
          isLive(product, isOnAir),
      );
  return [
    {
      title: "찾은 상품",
      products: products.filter((product) => !product.similar),
    },
    { title: "비슷한 방송", products: onTop },
    {
      title: "비슷한 상품",
      products: products.filter(
        (product) => product.similar && !onTop.includes(product),
      ),
    },
  ].filter((group) => group.products.length > 0);
}

function isLive(
  { broadcastId }: FoundProduct,
  isOnAir: (id: number) => boolean,
) {
  return broadcastId !== null && isOnAir(broadcastId);
}

function messages(
  found: SearchResult,
  playing: boolean,
  isOnAir: (id: number) => boolean,
) {
  const { ignored, missing } = found;
  // 모르는 말을 빼고 튼 방송을 맞는 방송이라고 하지 않는다.
  const rest =
    missing ?? (ignored && playing ? null : summary(found, playing, isOnAir));
  return [ignored, rest].filter((message) => message !== null);
}

function summary(
  { match, live, products }: SearchResult,
  playing: boolean,
  isOnAir: (id: number) => boolean,
) {
  if (live && !playing) {
    return match === "SIMILAR"
      ? "비슷한 방송이 방금 끝났어요."
      : "맞는 방송이 방금 끝났어요.";
  }
  const onAir = products.filter((product) => isLive(product, isOnAir));
  if (match === "SIMILAR") {
    if (playing) return "검색어와 비슷한 방송을 찾았어요.";
    return onAir.length > 0
      ? "맞는 방송이 없어요. 비슷한 방송을 보여 드려요. 누르면 방송으로 들어가요."
      : "맞는 방송이 없어요. 비슷한 상품을 보여 드려요.";
  }
  if (playing) return null;
  // 가격이나 색만 적으면 방송을 고르지 못해 크게 틀지 않지만, 아래에 방송 중인 상품이 있을 수 있다.
  if (onAir.some((product) => !product.similar)) {
    return "맞는 상품을 찾았어요. 방송 중인 상품을 누르면 방송으로 들어가요.";
  }
  return onAir.length > 0
    ? "지금은 맞는 방송이 없어요. 맞는 상품과 비슷한 방송을 보여 드려요."
    : "지금 방송 중인 상품은 없어요.";
}

function LiveNow({
  live,
  onEnter,
}: {
  live: FoundLive;
  onEnter: (broadcastId: number) => void;
}) {
  const { broadcastId, title, hostNickname, playbackUrl, product } = live;
  const enter = {
    to: `/broadcasts/${broadcastId}`,
    onClick: () => onEnter(broadcastId),
  };

  return (
    <section
      aria-labelledby="found-live"
      className="found-live mb-10 grid overflow-hidden"
    >
      <div className="found-visual">
        <div className="salgu-preview relative h-full overflow-hidden">
          <Poster image={product.imageUrl} label="상품 사진" />
          {playbackUrl && (
            <Preview key={playbackUrl} url={playbackUrl} sound>
              {/* 옆의 '방송 들어가기'와 같은 곳이라 키보드로는 한 번만 멈춘다. */}
              <Link
                {...enter}
                tabIndex={-1}
                aria-hidden
                className="absolute inset-0"
              >
                <PlayMark />
              </Link>
            </Preview>
          )}
        </div>
      </div>
      <div className="found-info flex min-w-0 flex-col justify-center gap-5 p-5 lg:p-8 xl:p-10">
        <div className="wrap-anywhere">
          <Badges onAir />
          <h2
            id="found-live"
            className="mt-3 text-heading-20 font-extrabold break-keep md:text-heading-24"
          >
            {title}
          </h2>
          <p className="mt-2 text-body-14 font-semibold text-gray-500">
            {hostNickname}
          </p>
          <p className="mt-5 text-title-16 font-semibold">{product.name}</p>
          <b className="mt-1 block text-heading-20 font-extrabold tabular-nums">
            {won(product.price)}
          </b>
          <p className="mt-1 text-body-14 text-gray-500">{product.reason}</p>
        </div>
        <LinkButton {...enter} tone="primary" className="min-h-12 gap-2">
          <SolidPlay />
          방송 들어가기
        </LinkButton>
      </div>
    </section>
  );
}

/** 방송 중이면 그 방송으로, 아니면 상품 상세로 간다. */
function FoundCard({
  product,
  isOnAir,
  onEnter,
}: {
  product: FoundProduct;
  isOnAir: (broadcastId: number) => boolean;
  onEnter: (broadcastId: number) => void;
}) {
  const { id, broadcastId, reason } = product;
  if (broadcastId === null || !isOnAir(broadcastId)) {
    return (
      <ProductCard product={product} to={`/products/${id}`} note={reason} />
    );
  }
  return (
    <ProductCard
      product={product}
      onAir
      to={`/broadcasts/${broadcastId}`}
      onClick={() => onEnter(broadcastId)}
      note={reason}
    />
  );
}
