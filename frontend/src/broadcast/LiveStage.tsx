import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useState, useSyncExternalStore } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { LiveCard } from "./LiveCard";
import { PlayMark, Preview } from "./Preview";
import { tileOf } from "./tile";
import { newTimeLeft, type TimeLeft } from "./timeLeft";

/** 작은 방송이 큰 방송의 옆에 놓이는 너비. Tailwind의 lg와 같다. */
const WIDE = "(width >= 64rem)";

/** 큰 방송 하나와 작은 방송 둘. 휴대폰에서는 큰 방송 아래에 작은 방송이 나란히 온다. */
export const WALL =
  "grid grid-cols-2 gap-3 lg:grid-cols-[minmax(0,2fr)_minmax(0,1fr)] lg:gap-4";

/** 나머지 방송 한 줄. 컴퓨터에서는 네 개가 보이고, 더 있으면 옆으로 넘긴다. 넘길 것이 없어도 스크롤 막대의 높이를 비워 두어
    방송이 늘 때 아래가 밀리지 않는다. */
export const ROW =
  "grid auto-cols-[13rem] grid-flow-col gap-3 overflow-x-auto [scrollbar-width:none] lg:auto-cols-[calc((100%-3rem)/4)] lg:gap-4 lg:overflow-x-scroll lg:[scrollbar-color:var(--color-dark-line)_transparent] lg:[scrollbar-width:thin]";

/** 큰 방송 옆에 놓는 수. */
const BESIDE = 2;

/** 하나를 크게, 둘을 그 옆에, 나머지를 아래 한 줄에 놓는다. 어느 것이든 누르면 그 방송에 들어간다. */
export function LiveStage({
  broadcasts,
  outdated,
  still,
}: {
  broadcasts: LiveBroadcast[];
  /** 영상을 틀지 않는다. */
  still: boolean;
  /** 새로 읽지 못해 이미 끝난 방송이 있을 수 있다. */
  outdated: boolean;
}) {
  const [bigId, setBigId] = useState(broadcasts[0].id);
  const isWide = useIsWide();
  // 창 너비가 바뀌거나 자리를 옮겨 영상이 다시 나와도 30초를 처음부터 세지 않는다.
  const [timesLeft] = useState(() => new Map<number, TimeLeft>());
  const timeLeftOf = (id: number) => {
    const timeLeft = timesLeft.get(id) ?? newTimeLeft();
    timesLeft.set(id, timeLeft);
    return timeLeft;
  };
  // 보는 사이에 새 방송이 켜져도 큰 방송은 끝날 때까지 바꾸지 않는다.
  const big = broadcasts.find(({ id }) => id === bigId) ?? broadcasts[0];
  if (big.id !== bigId) setBigId(big.id);
  const others = broadcasts.filter(({ id }) => id !== big.id);
  const beside = others.slice(0, BESIDE);
  const rest = others.slice(BESIDE);

  return (
    <>
      {outdated && (
        <p role="status" className="mb-2 text-body-14 text-dark-muted">
          새로 불러오지 못했어요
        </p>
      )}
      <div className={WALL}>
        <BigTile
          key={big.id}
          broadcast={big}
          playing={!still}
          timeLeft={timeLeftOf(big.id)}
          beside={beside.length}
        />
        {beside.map((broadcast) => (
          <SmallTile
            key={broadcast.id}
            broadcast={broadcast}
            playing={!still && isWide}
            timeLeft={timeLeftOf(broadcast.id)}
            tall={beside.length === 1}
          />
        ))}
      </div>
      {rest.length > 0 && (
        <div className="mt-8 lg:mt-10">
          <p className="mb-3 text-heading-20 font-bold md:text-heading-24">
            다른 방송도 하고 있어요
          </p>
          {/* 키보드로 고른 카드의 테두리가 잘리지 않게 둘레를 4px 넓힌다. */}
          <ul className={`-mx-4 -my-1 px-4 py-1 lg:-mx-1 lg:px-1 ${ROW}`}>
            {rest.map((broadcast) => (
              <li key={broadcast.id}>
                <LiveCard broadcast={broadcast} />
              </li>
            ))}
          </ul>
        </div>
      )}
    </>
  );
}

function useIsWide() {
  return useSyncExternalStore(
    (onChange) => {
      const wide = matchMedia(WIDE);
      wide.addEventListener("change", onChange);
      return () => wide.removeEventListener("change", onChange);
    },
    () => matchMedia(WIDE).matches,
  );
}

function BigTile({
  broadcast,
  playing,
  timeLeft,
  beside,
}: {
  broadcast: LiveBroadcast;
  playing: boolean;
  timeLeft: TimeLeft;
  /** 옆에 놓인 방송의 수. */
  beside: number;
}) {
  const alone = beside === 0;
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group flex flex-col overflow-hidden rounded-xl text-gray-900 max-lg:col-span-2 ${alone ? "lg:col-span-2 lg:flex-row" : "lg:row-span-2"} ${tileOf(id)} ${FOCUS}`}
    >
      <Screen
        broadcast={broadcast}
        playing={playing}
        timeLeft={timeLeft}
        className={
          alone
            ? "lg:w-2/3"
            : beside === 1
              ? ""
              : "lg:aspect-auto lg:min-h-0 lg:flex-1"
        }
      >
        <Badges onAir />
      </Screen>
      <span
        className={`flex justify-between gap-4 p-4 wrap-anywhere max-sm:flex-col sm:items-end lg:px-6 lg:py-5 ${alone ? "lg:w-1/3 lg:flex-col lg:items-stretch" : ""}`}
      >
        <span className="min-w-0">
          <b className="line-clamp-2 text-heading-20 font-extrabold break-keep max-lg:min-h-[2lh] lg:text-heading-28">
            {title}
          </b>
          <span className="mt-1 flex min-h-7 items-baseline gap-2 lg:mt-2">
            <span className="truncate text-body-14 font-medium">
              {hostNickname}
            </span>
            {product && (
              <b className="shrink-0 text-heading-20 font-extrabold tabular-nums">
                {won(product.price)}
              </b>
            )}
          </span>
        </span>
        {/* 타일 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="flex min-h-12 shrink-0 items-center justify-center rounded-lg bg-gray-900 px-5 text-body-15 font-bold text-white transition-colors group-hover:bg-gray-900/85">
          방송 들어가기
        </span>
      </span>
    </Link>
  );
}

function SmallTile({
  broadcast,
  playing,
  timeLeft,
  tall,
}: {
  broadcast: LiveBroadcast;
  playing: boolean;
  timeLeft: TimeLeft;
  /** 혼자 옆자리를 다 쓴다. */
  tall: boolean;
}) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group flex min-w-0 flex-col overflow-hidden rounded-xl text-gray-900 ${tall ? "max-lg:col-span-2 lg:row-span-2" : ""} ${tileOf(id)} ${FOCUS}`}
    >
      <Screen
        broadcast={broadcast}
        playing={playing}
        timeLeft={timeLeft}
        className={tall ? "lg:min-h-0 lg:flex-1" : ""}
      >
        <Badges onAir />
      </Screen>
      <span className="p-3 wrap-anywhere lg:px-4">
        <b className="line-clamp-2 min-h-[2lh] text-body-14 font-bold break-keep lg:line-clamp-1 lg:min-h-0 lg:text-title-16">
          {title}
        </b>
        <span className="mt-1 flex justify-between gap-2 text-body-14">
          <span className="truncate">{hostNickname}</span>
          <b className="min-h-[1lh] shrink-0 font-extrabold tabular-nums">
            {product && won(product.price)}
          </b>
        </span>
      </span>
    </Link>
  );
}

/** 영상 자리. 영상이 나오기 전이거나 없으면 소개하는 상품의 사진이 보인다. */
function Screen({
  broadcast: { id, product },
  playing,
  timeLeft,
  className,
  children,
}: {
  broadcast: LiveBroadcast;
  playing: boolean;
  timeLeft: TimeLeft;
  className: string;
  /** 왼쪽 위에 놓을 표시. */
  children: ReactNode;
}) {
  const { data: detail } = useQuery({
    ...broadcastQuery(id),
    enabled: playing,
  });
  return (
    <span
      // 사진의 흰 배경이 곱해질 바탕색이 이 안에도 있어야 한다. isolate의 바깥과는 섞이지 않는다.
      className={`relative isolate block aspect-video overflow-hidden ${tileOf(id)} ${className}`}
    >
      {product && (
        <img
          src={product.imageUrl}
          alt=""
          className="absolute inset-0 size-full object-contain p-3 mix-blend-multiply"
        />
      )}
      {playing && detail?.playbackUrl && (
        <Preview url={detail.playbackUrl} timeLeft={timeLeft}>
          <PlayMark />
        </Preview>
      )}
      <span className="absolute top-3 left-3 flex lg:top-4 lg:left-4">
        {children}
      </span>
    </span>
  );
}
