import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, type ReactNode, useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { LiveCard } from "./LiveCard";
import { PlayMark, Preview } from "./Preview";

/** 정보가 영상의 옆에 놓이고, 아래의 목록에서 골라 볼 수 있는 너비. Tailwind의 lg와 같다. */
const WIDE = "(width >= 64rem)";

/** 왼쪽에 영상, 오른쪽에 정보. 휴대폰에서는 정보가 아래로 간다. */
export const STAGE =
  "grid gap-4 lg:grid-cols-[minmax(0,2.2fr)_minmax(0,1fr)] lg:gap-8";

/** 방송 카드 한 줄. 컴퓨터에서는 여섯 개가 보이고, 더 있으면 옆으로 넘긴다. */
export const LIVE_ROW =
  "grid auto-cols-[9.5rem] grid-flow-col gap-3 overflow-x-auto [scrollbar-width:none] lg:auto-cols-[calc((100%-5rem)/6)] lg:gap-4 lg:[scrollbar-width:thin]";

type Big = {
  broadcast: LiveBroadcast;
  /** 목록에서 눌러 고른 것인가. 처음부터 떠 있던 것이면 false. */
  picked: boolean;
};

/** 하나를 크게 보인다. 컴퓨터에서는 아래의 목록에서 고르고, 휴대폰에서는 아래에 나머지를 늘어놓는다. */
export function LiveStage({
  broadcasts,
  outdated,
}: {
  broadcasts: LiveBroadcast[];
  /** 새로 읽지 못해 이미 끝난 방송이 있을 수 있다. */
  outdated: boolean;
}) {
  const [big, setBig] = useState<Big>({
    broadcast: broadcasts[0],
    picked: false,
  });
  const live = broadcasts.find(({ id }) => id === big.broadcast.id);
  // 보는 사이에 새 방송이 켜져도 큰 방송은 끝날 때까지 바꾸지 않는다. 직접 고른 것은 끝나도 두고 끝났다고 알린다.
  if (!live && !big.picked) {
    setBig({ broadcast: broadcasts[0], picked: false });
  }
  return (
    <div className="relative">
      {live ? (
        <BigCard key={live.id} broadcast={live} />
      ) : (
        <EndedCard broadcast={big.broadcast} />
      )}
      {outdated && (
        <p
          role="status"
          className="absolute top-8 left-0 rounded-sm bg-black/70 px-2 text-caption-12 leading-6 text-white md:top-12 md:left-4"
        >
          새로 불러오지 못했어요
        </p>
      )}
      <List
        broadcasts={broadcasts}
        bigId={live?.id}
        onPick={(broadcast) => setBig({ broadcast, picked: true })}
      />
    </div>
  );
}

function BigCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id } = broadcast;
  const { data: detail } = useQuery(broadcastQuery(id));
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group rounded-xl ${STAGE} ${FOCUS}`}
    >
      <Screen broadcast={broadcast}>
        {detail?.playbackUrl && (
          <Preview url={detail.playbackUrl}>
            <PlayMark />
          </Preview>
        )}
        <span className="absolute top-3 left-4 flex md:top-4">
          <Badges onAir />
        </span>
      </Screen>
      <Words broadcast={broadcast}>
        {/* 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="flex min-h-14 items-center justify-center rounded-lg bg-brand-600 px-4 text-body-15 font-bold text-white transition-colors group-hover:bg-brand-600/90 group-active:bg-brand-600/80">
          방송 들어가기
        </span>
      </Words>
    </Link>
  );
}

/** 골라서 보던 방송이 끝났을 때. 말없이 다른 방송으로 바꾸면 고른 것이 사라진 까닭을 모른다. */
function EndedCard({ broadcast }: { broadcast: LiveBroadcast }) {
  return (
    <div className={STAGE}>
      <Screen broadcast={broadcast}>
        <p
          role="status"
          className="absolute top-3 left-4 rounded-sm bg-gray-900 px-2 text-caption-12 leading-6 font-bold text-white md:top-4"
        >
          방송이 끝났어요
        </p>
      </Screen>
      <Words broadcast={broadcast}>
        <span className="flex min-h-14 items-center text-body-14 break-keep text-gray-600">
          아래에서 다른 방송을 골라 보세요
        </span>
      </Words>
    </div>
  );
}

/** 영상이 나오기 전이거나 없으면 소개하는 상품의 사진이 보인다. */
function Screen({
  broadcast: { product },
  children,
}: {
  broadcast: LiveBroadcast;
  children: ReactNode;
}) {
  return (
    <span className="relative isolate block aspect-video overflow-hidden bg-gray-100 max-md:-mx-4 max-md:-mt-4 md:rounded-xl">
      {product && (
        <img
          src={product.imageUrl}
          alt=""
          className="absolute inset-0 size-full object-contain mix-blend-multiply"
        />
      )}
      {children}
    </span>
  );
}

/** 제목의 길이와 상관없이 크기가 같다. 고를 때마다 버튼이 움직이지 않게 하려는 것이다. */
function Words({
  broadcast: { title, hostNickname, product },
  children,
}: {
  broadcast: LiveBroadcast;
  children: ReactNode;
}) {
  return (
    <span className="flex min-w-0 flex-col wrap-anywhere lg:h-0 lg:min-h-full">
      <b className="line-clamp-2 min-h-[2lh] text-heading-20 font-bold break-keep md:text-heading-24 lg:line-clamp-3 lg:min-h-0 xl:text-heading-28">
        {title}
      </b>
      <span className="mt-1 truncate text-body-14 text-gray-600 lg:mt-2">
        {hostNickname}
      </span>
      <span className="mt-auto grid gap-4 max-lg:mt-4">
        <span className="flex h-16 items-center gap-3 lg:h-20 lg:border-t lg:border-gray-200 lg:pt-4">
          {product && (
            <>
              <span className="size-16 shrink-0 overflow-hidden rounded-lg bg-gray-100">
                <img
                  src={product.imageUrl}
                  alt=""
                  className="size-full object-cover mix-blend-multiply"
                />
              </span>
              <span className="min-w-0">
                <span className="block truncate text-body-14">
                  {product.name}
                </span>
                <b className="block text-heading-20 font-extrabold tabular-nums">
                  {won(product.price)}
                </b>
              </span>
            </>
          )}
        </span>
        {children}
      </span>
    </span>
  );
}

function List({
  broadcasts,
  bigId,
  onPick,
}: {
  broadcasts: LiveBroadcast[];
  /** 지금 크게 보이는 방송. 보던 방송이 끝났으면 없다. */
  bigId: number | undefined;
  onPick: (broadcast: LiveBroadcast) => void;
}) {
  // 하나뿐이면 큰 자리와 같은 방송이라 되풀이하지 않는다. 고른 방송이 끝난 뒤에는 하나만 남아도 보여야 들어갈 수 있다.
  if (broadcasts.every(({ id }) => id === bigId)) return null;
  /** 컴퓨터에서 처음 누르면 큰 자리에 띄우고, 떠 있는 것을 누르면 들어간다. 휴대폰에서는 바로 들어간다. */
  const pick = (event: MouseEvent, broadcast: LiveBroadcast) => {
    const newTab = event.ctrlKey || event.metaKey || event.shiftKey;
    if (broadcast.id === bigId || newTab || !matchMedia(WIDE).matches) return;
    event.preventDefault();
    onPick(broadcast);
  };
  return (
    <div className="mt-10">
      <p className="mb-3 flex items-baseline gap-2 text-heading-20 font-bold md:text-heading-24">
        지금 방송 중
        <span className="text-title-16 text-gray-600 tabular-nums md:text-heading-20">
          {broadcasts.length}
        </span>
      </p>
      {/* 고른 카드의 테두리가 잘리지 않게 둘레를 4px 넓힌다. */}
      <ul className={`-mx-4 -my-1 px-4 py-1 lg:-mx-1 lg:px-1 ${LIVE_ROW}`}>
        {broadcasts.map((broadcast) => (
          <li
            key={broadcast.id}
            className={broadcast.id === bigId ? "max-lg:hidden" : ""}
          >
            <LiveCard
              tall
              broadcast={broadcast}
              isBig={broadcast.id === bigId}
              onClick={(event) => pick(event, broadcast)}
            />
          </li>
        ))}
      </ul>
    </div>
  );
}
