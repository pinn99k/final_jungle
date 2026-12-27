import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";
import { liveBroadcastsQuery, searchQuery } from "../api/queries";
import {
  chooseFound,
  type FoundLive,
  type FoundProduct,
  type SearchResult,
} from "../api/search";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { LivePlayer } from "../broadcast/LivePlayer";
import { won } from "../ui/format";
import { Notice } from "../ui/parts";

const CHECK_MS = 10_000;

/** 찾은 결과. 맞는 방송이 있으면 맨 위에서 크게 틀고, 아래에 상품을 놓는다. */
export function SearchResults({ sentence }: { sentence: string }) {
  const {
    data: found,
    error,
    refetch,
    dataUpdatedAt,
  } = useQuery(searchQuery(sentence));
  const isOnAir = useOnAir(dataUpdatedAt);

  if (!found) {
    return error ? (
      <Notice onRetry={refetch}>{error.message}</Notice>
    ) : (
      <Notice>찾는 중</Notice>
    );
  }
  if (found.match === "NONE") {
    return (
      <>
        <Notice>맞는 방송과 상품이 없어요. 말을 바꿔서 다시 찾아보세요.</Notice>
        <LiveBroadcasts />
      </>
    );
  }
  const live =
    found.live && isOnAir(found.live.broadcastId) ? found.live : null;
  const choose = (broadcastId: number) =>
    chooseFound(found.id, broadcastId).catch((failure: Error) =>
      // 기록이 빠질 뿐이라 방송에 들어가는 것을 막지 않는다.
      console.warn("고른 방송을 남기지 못함:", failure.name),
    );

  return (
    <>
      <p role="status" className="mb-6 text-body-15">
        {summary(found, live !== null, isOnAir)}
      </p>
      {live && <LiveNow live={live} onEnter={choose} />}
      <section aria-labelledby="found-products">
        <h2 id="found-products" className="mb-4 text-heading-20 font-bold">
          {found.match === "SIMILAR" ? "비슷한 것" : "찾은 상품"}
        </h2>
        <ul className="grid grid-cols-2 gap-x-4 gap-y-8 lg:grid-cols-4">
          {found.products.map((product) => (
            <li key={product.id}>
              <ProductCard
                product={product}
                onAir={
                  product.broadcastId !== null && isOnAir(product.broadcastId)
                }
                onEnter={choose}
              />
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}

function summary(
  { match, live, products }: SearchResult,
  playing: boolean,
  isOnAir: (id: number) => boolean,
) {
  if (live && !playing) return "맞는 방송이 방금 끝났어요.";
  if (match === "SIMILAR") {
    return playing
      ? "똑같은 것은 없어서 비슷한 방송을 보여 드려요."
      : "맞는 방송이 없어요. 비슷한 상품을 보여 드려요.";
  }
  if (playing) return "맞는 방송을 찾았어요.";
  // 가격이나 색만 적으면 방송을 고르지 못해 크게 틀지 않지만, 아래에 방송 중인 상품이 있을 수 있다.
  return products.some(
    ({ broadcastId }) => broadcastId !== null && isOnAir(broadcastId),
  )
    ? "맞는 상품을 찾았어요. 방송 중인 상품을 누르면 방송으로 들어가요."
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
  // 누르지 않았는데 소리가 나면 놀란다. 소리 없이 시작한다.
  const [muted, setMuted] = useState(true);
  const { broadcastId, title, hostNickname, playbackUrl, product } = live;

  return (
    <section
      aria-labelledby="found-live"
      className="mb-12 grid gap-4 lg:grid-cols-3 lg:gap-6"
    >
      <div className="lg:col-span-2">
        {playbackUrl ? (
          <LivePlayer
            key={playbackUrl}
            url={playbackUrl}
            muted={muted}
            onMute={setMuted}
          />
        ) : (
          <img
            src={product.imageUrl}
            alt=""
            className="aspect-video w-full bg-gray-100 object-contain"
          />
        )}
      </div>
      <div className="flex min-w-0 flex-col gap-4">
        <div className="wrap-anywhere">
          <h2 id="found-live" className="text-heading-20 font-bold">
            <OnAirBadge /> {title}
          </h2>
          <p className="text-body-14 text-gray-500">{hostNickname}</p>
          <p className="mt-2 text-body-15">
            {product.name} <b>{won(product.price)}</b>
          </p>
          <p className="text-body-14">{product.reason}</p>
        </div>
        <Link
          to={`/broadcasts/${broadcastId}`}
          onClick={() => onEnter(broadcastId)}
          className="inline-flex min-h-14 items-center justify-center bg-brand-600 px-5 text-body-15 font-bold text-white hover:bg-brand-600/90"
        >
          방송 들어가기
        </Link>
      </div>
    </section>
  );
}

/** 방송 중인 상품만 누를 수 있다. 상품만 따로 보는 화면은 아직 없다. */
function ProductCard({
  product,
  onAir,
  onEnter,
}: {
  product: FoundProduct;
  onAir: boolean;
  onEnter: (broadcastId: number) => void;
}) {
  const { name, imageUrl, price, soldOut, reason, broadcastId } = product;
  const content = (
    <>
      <img
        src={imageUrl}
        alt=""
        loading="lazy"
        className="mb-3 aspect-square w-full bg-gray-100 object-cover"
      />
      <span className="flex flex-wrap gap-1 empty:hidden">
        {onAir && <OnAirBadge />}
        {soldOut && (
          <span className="rounded-xs bg-danger-soft px-2 text-caption-12 leading-5.5 font-bold text-danger">
            품절
          </span>
        )}
      </span>
      <span className="mt-1 line-clamp-2 text-body-15 wrap-anywhere">
        {name}
      </span>
      <b className="block text-title-16">{won(price)}</b>
      <span className="mt-1 block text-body-14 wrap-anywhere text-gray-500">
        {reason}
      </span>
    </>
  );

  if (!onAir || broadcastId === null) return <div>{content}</div>;
  return (
    <Link
      to={`/broadcasts/${broadcastId}`}
      onClick={() => onEnter(broadcastId)}
      className="block"
    >
      {content}
    </Link>
  );
}

function OnAirBadge() {
  return (
    <span className="inline-block rounded-xs bg-signal px-2 align-middle text-caption-12 leading-5.5 font-bold text-white">
      방송 중
    </span>
  );
}
