import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useLayoutEffect, useRef, useState } from "react";
import { Link, useSearchParams } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { liveBroadcastsQuery } from "../api/queries";
import { won } from "../ui/format";
import { Badges } from "../ui/Badges";
import { NextIcon, PrevIcon } from "../ui/icons";
import { FOCUS, Notice } from "../ui/parts";
import { Categories } from "./Categories";

const REFRESH_MS = 10_000;
const CATEGORY = "category";
/** 카드가 없을 때도 카드만큼 차지하는 자리. */
const PLACE = "flex min-h-90 items-center justify-center md:min-h-105";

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
        <div className="mb-3 flex min-w-0 items-baseline gap-3 md:mb-0">
          <h2
            id="live-broadcasts"
            className="shrink-0 text-heading-20 font-bold md:text-heading-24"
          >
            방송 중
          </h2>
          {/* 줄을 따로 두면 아래가 밀린다. */}
          {broadcasts && error && (
            <p role="status" className="truncate text-caption-13 text-warning">
              새로 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
            </p>
          )}
        </div>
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
      {broadcasts && <List broadcasts={broadcasts} category={category} />}
      {!broadcasts && error && (
        <div className={PLACE}>
          <Notice onRetry={refetch}>{error.message}</Notice>
        </div>
      )}
      {/* 다 읽었을 때 아래의 상품이 밀리지 않게 카드와 같은 높이로 자리를 잡아 둔다. */}
      {!broadcasts && !error && (
        <p
          role="status"
          className={`${PLACE} rounded-xl bg-gray-100 text-body-14`}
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
      <div className={PLACE}>
        <Notice>
          {/* 고른 이름은 주소에서 오므로 아주 길 수도 있다. */}
          <span className="wrap-anywhere">
            {`지금 '${category}' 방송이 없어요. '전체'를 누르면 다른 방송이 보여요.`}
          </span>
        </Notice>
      </div>
    );
  }
  // 카테고리를 바꾸면 처음부터 보이게 새로 그린다.
  return <Row key={category} broadcasts={shown} />;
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
            <Card broadcast={broadcast} isOnly={broadcasts.length === 1} />
          </li>
        ))}
      </ul>
      {broadcasts.length > 3 && (
        <>
          <Arrow
            side="-left-5"
            label="앞 방송"
            isEnd={edge === "start"}
            onClick={() => move(-1)}
          >
            <PrevIcon />
          </Arrow>
          <Arrow
            side="-right-5"
            label="다음 방송"
            isEnd={edge === "end"}
            onClick={() => move(1)}
          >
            <NextIcon />
          </Arrow>
        </>
      )}
    </div>
  );
}

/** 더 넘길 것이 없으면 숨긴다. 없애면 키보드로 누르던 사람이 자리를 잃으므로 고른 동안은 보인다. */
function Arrow({
  side,
  label,
  isEnd,
  onClick,
  children,
}: {
  side: string;
  label: string;
  isEnd: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      aria-disabled={isEnd}
      onClick={onClick}
      className={`absolute top-1/2 hidden size-11 -translate-y-1/2 items-center justify-center rounded-full bg-white shadow-float md:flex ${isEnd ? "pointer-events-none opacity-0 focus-visible:opacity-100" : ""} ${side} ${FOCUS}`}
    >
      {children}
    </button>
  );
}

/**
 * isOnly는 방송이 하나뿐일 때다. 컴퓨터에서는 카드가 아주 넓어져 정사각 사진이 반 넘게 잘리므로, 사진은 오른쪽 절반에
 * 두고 글자는 왼쪽에 둔다.
 */
function Card({
  broadcast,
  isOnly,
}: {
  broadcast: LiveBroadcast;
  isOnly: boolean;
}) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group relative flex h-90 flex-col justify-end overflow-hidden rounded-xl text-white md:h-105 ${product && !isOnly ? "bg-gray-100" : "bg-gray-900"} ${FOCUS}`}
    >
      {product && (
        <img
          src={product.imageUrl}
          alt=""
          className={`absolute inset-0 size-full object-cover transition-transform duration-200 motion-safe:group-hover:scale-103 ${isOnly ? "md:left-1/2 md:w-1/2" : ""}`}
        />
      )}
      {/* 사진 위의 글자가 읽히게 아래쪽만 어둡게 한다. */}
      <span
        className={`absolute inset-0 bg-linear-to-t from-black/80 via-black/55 via-45% to-transparent to-75% ${isOnly ? "md:hidden" : ""}`}
      />
      <span className="absolute top-3 left-3">
        <Badges onAir />
      </span>
      <span
        className={`relative block p-4 wrap-anywhere ${isOnly ? "md:w-1/2" : ""}`}
      >
        <b
          className={`line-clamp-2 text-heading-20 font-bold break-keep ${isOnly ? "md:text-heading-28" : ""}`}
        >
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
