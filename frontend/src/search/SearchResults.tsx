import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import { liveBroadcastsQuery, searchQuery } from "../api/queries";
import {
  chooseFound,
  type FoundLive,
  type FoundProduct,
  type SearchResult,
} from "../api/search";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { PlayMark, Preview } from "../broadcast/Preview";
import { CategoryRow } from "../products/CategoryRow";
import { ProductCard } from "../products/ProductCard";
import { LoadingProducts } from "../products/ProductList";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { MoreButton } from "../ui/MoreButton";
import { CARD_GRID, LinkButton, Notice, Skeleton } from "../ui/parts";
import { ToTop } from "../ui/ToTop";

/** 왼쪽에 영상, 오른쪽에 정보. 휴대폰에서는 정보가 아래로 간다. */
const STAGE =
  "grid gap-4 lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1fr)] lg:gap-8";

const CHECK_MS = 10_000;

/** 찾은 결과. 맞는 방송이 있으면 맨 위에서 크게 틀고, 아래에 상품을 놓는다. */
export function SearchResults({ sentence }: { sentence: string }) {
  const search = useInfiniteQuery(searchQuery(sentence));
  const { data, error, refetch } = search;
  // 방송과 맨 위의 글은 처음 찾은 것을 따른다. 이어서 볼 때 바뀌지 않는다.
  const found = data?.pages[0];
  // dataUpdatedAt은 이어서 볼 때도 바뀌어, 내린 방송이 다시 나온다.
  const isOnAir = useOnAir(found?.foundAt ?? 0);

  if (!found) {
    return error ? (
      <Notice onRetry={refetch}>{error.message}</Notice>
    ) : (
      <Loading />
    );
  }
  if (found.match === "NONE") {
    return (
      <>
        <Notice>맞는 방송과 상품이 없어요. 말을 바꿔서 다시 찾아보세요.</Notice>
        {/* 찾던 방송이 아니라서 보는 사람마다 요금이 나가는 영상은 틀지 않는다. */}
        <LiveBroadcasts still />
        <CategoryRow />
      </>
    );
  }
  const live =
    found.live && isOnAir(found.live.broadcastId) ? found.live : null;
  const choose = (broadcastId: number) =>
    found.id &&
    chooseFound(found.id, broadcastId).catch((failure: Error) =>
      // 기록이 빠질 뿐이라 방송에 들어가는 것을 막지 않는다.
      console.warn("고른 방송을 남기지 못함:", failure.name),
    );

  return (
    <>
      <h1 className="sr-only">찾은 결과</h1>
      <p role="status" className="mb-4 text-title-16 font-bold wrap-anywhere">
        {messages(found, live !== null, isOnAir).map((message) => (
          <span key={message} className="block">
            {message}
          </span>
        ))}
      </p>
      {live && <LiveNow live={live} onEnter={choose} />}
      {groups(data.pages, isOnAir).map(({ title, products }) => (
        <section key={title} aria-label={title} className="mb-12">
          <h2 className="mb-4 text-heading-20 font-bold md:text-heading-24">
            {title}
          </h2>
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
      ))}
      <MoreButton {...search} />
      <ToTop />
    </>
  );
}

function Loading() {
  return (
    <>
      <p role="status" className="mb-4 text-title-16 font-bold">
        찾는 중이에요
      </p>
      <div className={`mb-12 ${STAGE}`}>
        <Skeleton className="aspect-video max-md:-mx-4 max-md:rounded-none" />
        <div className="grid content-start gap-3">
          <Skeleton className="h-8" />
          <Skeleton className="h-8 w-2/3" />
          <Skeleton className="h-5 w-1/4" />
        </div>
      </div>
      <LoadingProducts />
    </>
  );
}

/** 맞는 것과 비슷한 것을 섞지 않는다. 비슷한 것은 방송으로 들어갈 수 있는 것을 먼저 보여 준다. 찾는 것과 반대인 상품은 방송 중이어도 맨 뒤에 둔다. */
function groups(pages: SearchResult[], isOnAir: (id: number) => boolean) {
  // 보는 사이에 방송이 켜지거나 꺼진 상품은 자리가 바뀌어 다음 묶음에 또 올 수 있다.
  const seen = new Set<number>();
  const products = pages
    .flatMap((page) => page.products)
    .filter(({ id }) => !seen.has(id) && seen.add(id));
  // 이어서 본 것까지 올리면 '상품 더 보기'를 누른 자리에서 보이지 않는 위쪽에 끼어든다.
  const onTop = pages[0].products.filter(
    (product) =>
      product.similar && !product.opposite && isLive(product, isOnAir),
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
    if (playing) return "똑같은 것은 없어서 비슷한 방송을 보여 드려요.";
    return onAir.length > 0
      ? "맞는 방송이 없어요. 비슷한 방송을 보여 드려요. 누르면 방송으로 들어가요."
      : "맞는 방송이 없어요. 비슷한 상품을 보여 드려요.";
  }
  if (playing) return "맞는 방송을 찾았어요.";
  // 가격이나 색만 적으면 방송을 고르지 못해 크게 틀지 않지만, 아래에 방송 중인 상품이 있을 수 있다.
  if (onAir.some((product) => !product.similar)) {
    return "맞는 상품을 찾았어요. 방송 중인 상품을 누르면 방송으로 들어가요.";
  }
  return onAir.length > 0
    ? "지금은 맞는 방송이 없어요. 맞는 상품과 비슷한 방송을 보여 드려요."
    : "지금은 맞는 방송이 없어요. 맞는 상품만 보여 드려요.";
}

/** 결과를 보는 동안 끝난 방송을 내린다. 결과를 받은 뒤에 읽은 목록만 믿는다. */
function useOnAir(foundAt: number) {
  const { data: broadcasts, dataUpdatedAt } = useQuery({
    ...liveBroadcastsQuery,
    refetchInterval: CHECK_MS,
    refetchOnWindowFocus: true,
  });
  return (id: number) =>
    !broadcasts ||
    dataUpdatedAt <= foundAt ||
    broadcasts.some((broadcast) => broadcast.id === id);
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
    <section aria-labelledby="found-live" className={`mb-12 ${STAGE}`}>
      <div>
        <div className="relative isolate aspect-video overflow-hidden bg-gray-100 max-md:-mx-4 md:rounded-xl">
          <img
            src={product.imageUrl}
            alt=""
            className="absolute inset-0 size-full object-contain mix-blend-multiply"
          />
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
          <span className="absolute top-3 left-3 lg:top-4 lg:left-4">
            <Badges onAir />
          </span>
        </div>
      </div>
      <div className="flex min-w-0 flex-col gap-4 lg:justify-between">
        <div className="wrap-anywhere">
          <h2
            id="found-live"
            className="text-heading-20 font-bold break-keep md:text-heading-24 xl:text-heading-28"
          >
            {title}
          </h2>
          <p className="mt-1 text-body-14 text-gray-600">{hostNickname}</p>
          <p className="mt-4 text-body-14">{product.name}</p>
          <b className="block text-heading-20 font-extrabold tabular-nums">
            {won(product.price)}
          </b>
          <p className="mt-2 text-body-15 font-bold text-evidence">
            {product.reason}
          </p>
        </div>
        <LinkButton {...enter} tone="primary" className="min-h-14">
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
