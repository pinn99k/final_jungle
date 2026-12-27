import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useLayoutEffect, useRef, useState } from "react";
import { Link, useSearchParams } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { liveBroadcastsQuery } from "../api/queries";
import { won } from "../ui/format";
import { Badges } from "../ui/Badges";
import { HeartIcon, NextIcon, PrevIcon } from "../ui/icons";
import { FOCUS, Notice } from "../ui/parts";
import { Categories } from "./Categories";

const REFRESH_MS = 10_000;
const CATEGORY = "category";

/** 방송 중인 방송 목록. 새로 켠 방송이 나타나고 끝난 방송이 빠지도록 열어 둔 동안 다시 읽는다. */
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
      <div className="md:mb-4 md:flex md:items-center md:justify-between md:gap-6">
        <h2
          id="live-broadcasts"
          className="mb-3 text-heading-20 font-bold md:mb-0 md:text-heading-24"
        >
          방송 중
        </h2>
        {broadcasts ? (
          <Categories
            broadcasts={broadcasts}
            selected={category}
            onSelect={select}
          />
        ) : (
          <div className="mb-4 h-11 md:mb-0" />
        )}
      </div>
      {broadcasts && error && (
        <p role="status" className="mb-4 text-body-14 text-warning">
          새로 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
        </p>
      )}
      {broadcasts && <List broadcasts={broadcasts} category={category} />}
      {!broadcasts && error && (
        <Notice onRetry={refetch}>{error.message}</Notice>
      )}
      {/* 다 읽었을 때 아래의 상품이 밀리지 않게 카드와 같은 높이로 자리를 잡아 둔다. */}
      {!broadcasts && !error && (
        <p
          role="status"
          className="flex h-90 items-center justify-center rounded-xl bg-gray-100 text-body-14 md:h-105"
        >
          불러오는 중
        </p>
      )}
    </section>
  );
}

function List({
  broadcasts,
  category,
}: {
  broadcasts: LiveBroadcast[];
  category: string | null;
}) {
  const shown = broadcasts.filter(
    ({ categories }) => category === null || categories.includes(category),
  );
  if (broadcasts.length === 0) {
    return <Notice>지금 방송 중인 방송이 없어요.</Notice>;
  }
  if (shown.length === 0) {
    return (
      <div className="flex min-h-90 items-center justify-center md:min-h-105">
        <Notice>
          {/* 고른 이름은 주소에서 오므로 아주 길 수도 있다. */}
          <span className="wrap-anywhere">
            {`지금 '${category}' 방송이 없어요. '전체'를 누르면 다른 방송이 보여요.`}
          </span>
        </Notice>
      </div>
    );
  }
  return <Row broadcasts={shown} />;
}

/** 하나면 폭을 다 쓰고, 둘이면 반씩, 셋부터는 옆으로 넘긴다. */
function Row({ broadcasts }: { broadcasts: LiveBroadcast[] }) {
  const row = useRef<HTMLUListElement>(null);
  const [edge, setEdge] = useState<"start" | "end" | null>("start");
  const findEdge = () => {
    if (!row.current) return;
    const { scrollLeft, clientWidth, scrollWidth } = row.current;
    if (scrollLeft < 8) setEdge("start");
    else setEdge(scrollLeft + clientWidth > scrollWidth - 8 ? "end" : null);
  };
  // 넘기지 않아도 새 방송이 켜지거나 끝나면 끝의 자리가 달라진다.
  useLayoutEffect(findEdge, [broadcasts.length]);
  const move = (way: number) =>
    row.current?.scrollBy({ left: way * 384, behavior: "smooth" });
  return (
    <div className="relative">
      <ul
        ref={row}
        // 안팎의 4px은 키보드로 골랐을 때의 테두리가 잘리지 않게 둔 자리다.
        onScroll={findEdge}
        className="-mx-4 -my-1 flex snap-x scroll-px-4 gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:-mx-1 md:scroll-px-1 md:gap-4 md:px-1"
      >
        {broadcasts.map((broadcast) => (
          <li
            key={broadcast.id}
            className="min-w-0 flex-[1_0_17.5rem] snap-start md:flex-[1_0_calc((100%-2rem)/3)]"
          >
            <Card broadcast={broadcast} />
          </li>
        ))}
      </ul>
      {broadcasts.length > 3 && (
        <>
          {edge !== "start" && (
            <Arrow side="-left-5" label="앞 방송" onClick={() => move(-1)}>
              <PrevIcon />
            </Arrow>
          )}
          {edge !== "end" && (
            <Arrow side="-right-5" label="다음 방송" onClick={() => move(1)}>
              <NextIcon />
            </Arrow>
          )}
        </>
      )}
    </div>
  );
}

function Arrow({
  side,
  label,
  onClick,
  children,
}: {
  side: string;
  label: string;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className={`absolute top-1/2 hidden size-11 -translate-y-1/2 items-center justify-center rounded-full bg-white shadow-float md:flex ${side} ${FOCUS}`}
    >
      {children}
    </button>
  );
}

function Card({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group relative flex h-90 flex-col justify-end overflow-hidden rounded-xl bg-gray-900 text-white md:h-105 ${FOCUS}`}
    >
      {product && (
        <img
          src={product.imageUrl}
          alt=""
          className="absolute inset-0 size-full object-cover transition-transform duration-200 group-hover:scale-103 motion-reduce:transform-none"
        />
      )}
      {/* 사진 위의 글자가 읽히게 아래쪽만 어둡게 한다. */}
      <span className="absolute inset-0 bg-linear-to-t from-black/80 via-black/55 via-45% to-transparent to-75%" />
      <span className="absolute top-3 left-3">
        <Badges onAir />
      </span>
      {/* 미리 보기 전용: 사진 위에 얹힌 아이콘이 어떻게 보이는지 보는 자리다. 누를 수 없다. */}
      <span className="absolute top-2 right-2 inline-flex size-11 items-center justify-center">
        <HeartIcon className="size-7" />
      </span>
      <span className="relative block p-4 wrap-anywhere">
        <b className="line-clamp-2 text-heading-20 font-bold break-keep">
          {title}
        </b>
        <span className="mt-1 block text-body-14 text-white/85">
          {hostNickname}
        </span>
        {product && (
          <span className="mt-3 flex max-w-90 items-center gap-3 rounded-lg bg-white p-2 pr-3 text-gray-900">
            <img
              src={product.imageUrl}
              alt=""
              className="size-12 shrink-0 rounded-md bg-gray-100 object-cover"
            />
            <span className="min-w-0">
              <span className="block truncate text-caption-13">
                {product.name}
              </span>
              <b className="block text-title-16 font-extrabold tabular-nums">
                {won(product.price)}
              </b>
            </span>
          </span>
        )}
      </span>
    </Link>
  );
}
