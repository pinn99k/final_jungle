import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { Link, useSearchParams } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { liveBroadcastsQuery } from "../api/queries";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS, Notice } from "../ui/parts";
import { Categories } from "./Categories";

const REFRESH_MS = 10_000;
const CATEGORY = "category";
/** 방송이 몇 개든, 불러오는 중이든 같은 높이다. 달라지면 아래의 것이 밀린다. */
const PLACE = "h-116 lg:h-105";

/** 첫 화면 맨 위의 방송 자리와 카테고리. 새로 켠 방송이 나타나고 끝난 방송이 빠지도록 열어 둔 동안 다시 읽는다. */
export function LiveBroadcasts() {
  const {
    data: broadcasts,
    error,
    refetch,
  } = useQuery({
    ...liveBroadcastsQuery,
    // 가려 둔 동안에는 묻지 않고, 다시 보는 순간 바로 읽는다.
    refetchInterval: REFRESH_MS,
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });
  // 주소에 담아, 방송을 보고 뒤로 와도 고른 것이 그대로 있다.
  const [params, setParams] = useSearchParams();
  const category = params.get(CATEGORY) || null;
  // 고를 때마다 방문 기록을 쌓으면 뒤로 가기를 여러 번 눌러야 첫 화면을 벗어난다.
  const select = (name: string | null) =>
    setParams(name === null ? {} : { [CATEGORY]: name }, {
      replace: true,
      preventScrollReset: true,
    });

  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="sr-only">
        방송 중
      </h2>
      {broadcasts ? (
        <Stage
          broadcasts={broadcasts}
          category={category}
          outdated={error !== null}
        />
      ) : (
        <Empty>
          {error ? (
            <Notice onRetry={refetch}>{error.message}</Notice>
          ) : (
            <p role="status">불러오는 중</p>
          )}
        </Empty>
      )}
      <Categories selected={category} onSelect={select} />
    </section>
  );
}

function Empty({ children }: { children: ReactNode }) {
  return (
    <div
      className={`${PLACE} flex items-center justify-center rounded-xl bg-gray-100 text-body-14`}
    >
      {children}
    </div>
  );
}

/** 하나를 크게, 나머지는 옆(휴대폰은 아래)의 목록으로 보인다. */
function Stage({
  broadcasts,
  category,
  outdated,
}: {
  broadcasts: LiveBroadcast[];
  category: string | null;
  /** 새로 읽지 못해 이미 끝난 방송이 있을 수 있다. */
  outdated: boolean;
}) {
  const [bigId, setBigId] = useState<number>();
  const shown = broadcasts.filter(
    ({ categories }) => category === null || categories.includes(category),
  );
  if (shown.length === 0) {
    return (
      <Empty>
        <Notice>
          {category === null ? (
            "지금 방송 중인 방송이 없어요."
          ) : (
            // 고른 이름은 주소에서 오므로 아주 길 수도 있다.
            <span className="wrap-anywhere text-gray-900">
              {`지금 '${category}' 방송이 없어요. '전체'를 누르면 다른 방송이 보여요.`}
            </span>
          )}
        </Notice>
      </Empty>
    );
  }
  // 보는 사이에 새 방송이 켜져도, 누르려던 큰 방송은 끝날 때까지 바꾸지 않는다.
  const big = shown.find(({ id }) => id === bigId) ?? shown[0];
  if (big.id !== bigId) setBigId(big.id);
  const others = shown.filter(({ id }) => id !== big.id);
  return (
    <div
      className={`${PLACE} relative flex flex-col gap-3 lg:flex-row lg:gap-4`}
    >
      <BigCard broadcast={big} />
      {outdated && (
        <p
          role="status"
          className="absolute top-16 left-4 rounded-sm bg-black/70 px-2 text-caption-12 leading-6 text-white md:left-6"
        >
          새로 불러오지 못했어요
        </p>
      )}
      {others.length > 0 && (
        <Others broadcasts={others} total={shown.length} key={category} />
      )}
    </div>
  );
}

function BigCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group relative flex min-h-0 min-w-0 flex-1 flex-col justify-end overflow-hidden rounded-xl bg-gray-900 text-white ${FOCUS}`}
    >
      {product && (
        // 컴퓨터에서는 자리가 넓어 정사각 사진이 많이 잘리므로 오른쪽 절반에만 둔다.
        <img
          src={product.imageUrl}
          alt=""
          className="absolute inset-0 size-full object-cover transition-transform duration-200 motion-safe:group-hover:scale-103 md:left-1/2 md:w-1/2"
        />
      )}
      {/* 휴대폰에서는 글자가 사진 위에 오므로 아래쪽만 어둡게 한다. */}
      <span className="absolute inset-0 bg-linear-to-t from-black/85 via-black/60 via-55% to-transparent to-85% md:hidden" />
      <span className="absolute top-4 left-4 md:top-6 md:left-6">
        <Badges onAir />
      </span>
      <span className="relative block p-4 wrap-anywhere md:w-1/2 md:p-6">
        <b className="line-clamp-2 text-heading-24 font-bold break-keep md:line-clamp-3 md:text-heading-28">
          {title}
        </b>
        <span className="mt-1 block text-body-14 text-white/85">
          {hostNickname}
        </span>
        {product && (
          <span className="mt-4 block">
            <span className="block truncate text-body-14">{product.name}</span>
            <b className="block text-heading-20 font-extrabold tabular-nums">
              {won(product.price)}
            </b>
          </span>
        )}
        {/* 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="mt-4 flex min-h-12 items-center justify-center rounded-lg bg-brand-600 px-6 text-body-15 font-bold md:inline-flex">
          방송 들어가기
        </span>
      </span>
    </Link>
  );
}

function Others({
  broadcasts,
  total,
}: {
  broadcasts: LiveBroadcast[];
  total: number;
}) {
  return (
    <div className="flex shrink-0 flex-col lg:w-90 lg:rounded-xl lg:border lg:border-gray-200">
      <p className="hidden min-h-13 items-center gap-2 border-b border-gray-200 px-4 text-title-16 font-bold lg:flex">
        방송 중 <span className="text-brand-600 tabular-nums">{total}</span>
      </p>
      <ul className="-mx-4 -my-1 flex gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:m-0 lg:min-h-0 lg:flex-1 lg:flex-col lg:gap-0 lg:overflow-y-auto lg:p-2 lg:[scrollbar-width:thin]">
        {broadcasts.map((broadcast) => (
          <li key={broadcast.id} className="shrink-0 max-lg:w-70">
            <SmallCard broadcast={broadcast} />
          </li>
        ))}
      </ul>
    </div>
  );
}

function SmallCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`flex h-22 items-center gap-3 rounded-lg p-2 hover:bg-gray-100 max-lg:border max-lg:border-gray-200 ${FOCUS}`}
    >
      {product ? (
        <img
          src={product.imageUrl}
          alt=""
          className="size-18 shrink-0 rounded-md bg-gray-100 object-cover"
        />
      ) : (
        <span className="size-18 shrink-0 rounded-md bg-gray-100" />
      )}
      <span className="min-w-0">
        <b className="line-clamp-2 text-body-14 font-bold break-keep wrap-anywhere">
          {title}
        </b>
        <span className="block truncate text-caption-13 text-gray-500">
          {hostNickname}
          {product && ` · ${won(product.price)}`}
        </span>
      </span>
    </Link>
  );
}
