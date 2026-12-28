import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, type ReactNode, useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { LIVE_HEIGHT } from "./liveHeight";
import { PlayMark, type Played, Preview } from "./Preview";

/** 목록이 큰 자리의 옆에 놓이는 너비. Tailwind의 lg와 같다. */
const BESIDE = "(width >= 64rem)";

type Big = {
  broadcast: LiveBroadcast;
  /** 목록에서 눌러 고른 것인가. 처음부터 떠 있던 것이면 false. */
  picked: boolean;
};

/** 하나를 크게 보인다. 컴퓨터에서는 옆의 목록에서 고르고, 휴대폰에서는 아래에 나머지를 늘어놓는다. */
export function LiveStage({
  broadcasts,
  outdated,
  still,
}: {
  broadcasts: LiveBroadcast[];
  /** 새로 읽지 못해 이미 끝난 방송이 있을 수 있다. */
  outdated: boolean;
  /** 영상을 틀지 않는다. */
  still: boolean;
}) {
  const [big, setBig] = useState<Big>({
    broadcast: broadcasts[0],
    picked: false,
  });
  const [played] = useState<Played>(() => new Map());
  const live = broadcasts.find(({ id }) => id === big.broadcast.id);
  // 보는 사이에 새 방송이 켜져도 큰 방송은 끝날 때까지 바꾸지 않는다. 직접 고른 것은 끝나도 두고 끝났다고 알린다.
  if (!live && !big.picked) {
    setBig({ broadcast: broadcasts[0], picked: false });
  }
  return (
    <div
      className={`${LIVE_HEIGHT} relative flex flex-col gap-3 lg:flex-row lg:gap-4`}
    >
      {live ? (
        <BigCard key={live.id} broadcast={live} still={still} played={played} />
      ) : (
        <EndedCard broadcast={big.broadcast} />
      )}
      {outdated && (
        <p
          role="status"
          className="absolute top-11 left-3 rounded-sm bg-black/70 px-2 text-caption-12 leading-6 text-white md:top-12 md:left-4"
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

/** 방송 영상과 같은 16:9 화면이 주인공이고, 상품 정보는 그 오른쪽의 얇은 칸에 둔다. 휴대폰에서는 아래로 간다. */
const BIG =
  "flex min-h-0 flex-1 flex-col overflow-hidden rounded-xl text-white md:flex-row lg:flex-none";

function BigCard({
  broadcast,
  still,
  played,
}: {
  broadcast: LiveBroadcast;
  still: boolean;
  played: Played;
}) {
  const { id, product } = broadcast;
  const { data: detail } = useQuery({ ...broadcastQuery(id), enabled: !still });
  return (
    <Link to={`/broadcasts/${id}`} className={`group ${BIG} ${FOCUS}`}>
      <Screen>
        {still && product && (
          <img
            src={product.imageUrl}
            alt=""
            className="absolute inset-0 m-auto aspect-square h-5/6 rounded-lg object-cover"
          />
        )}
        {!still && detail?.playbackUrl && (
          <Preview url={detail.playbackUrl} played={played}>
            <PlayMark />
          </Preview>
        )}
        <span className="absolute top-3 left-3 md:top-4 md:left-4">
          <Badges onAir />
        </span>
      </Screen>
      <Words broadcast={broadcast}>
        {/* 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="flex min-h-12 items-center justify-center rounded-lg bg-brand-600 px-4 text-body-15 font-bold whitespace-nowrap group-hover:bg-brand-600/90 md:px-2">
          방송 들어가기
        </span>
      </Words>
    </Link>
  );
}

/** 골라서 보던 방송이 끝났을 때. 말없이 다른 방송으로 바꾸면 고른 것이 사라진 까닭을 모른다. */
function EndedCard({ broadcast }: { broadcast: LiveBroadcast }) {
  return (
    <div className={BIG}>
      <Screen>
        <p
          role="status"
          className="absolute top-3 left-3 rounded-sm bg-gray-900 px-2 text-caption-12 leading-6 font-bold text-white md:top-4 md:left-4"
        >
          방송이 끝났어요
        </p>
      </Screen>
      <Words broadcast={broadcast}>
        <span className="text-body-14 break-keep text-white/85 max-md:text-right">
          목록에서 다른 방송을 골라 보세요
        </span>
      </Words>
    </div>
  );
}

/** 영상이 나오기 전이거나 없으면 검은 화면이다. 높이는 liveHeight.ts와 같다. 부모가 늘려 준 높이만으로는 사파리가 16:9의 너비를 정하지 못한다. */
function Screen({ children }: { children: ReactNode }) {
  return (
    <span className="relative block min-h-0 min-w-0 flex-1 overflow-hidden bg-black lg:aspect-video lg:h-74 lg:flex-none xl:h-92">
      {children}
    </span>
  );
}

/** 제목의 길이와 상관없이 크기가 같다. 고를 때마다 화면과 버튼이 움직이지 않게 하려는 것이다. */
function Words({
  broadcast: { title, hostNickname, product },
  children,
}: {
  broadcast: LiveBroadcast;
  children: ReactNode;
}) {
  return (
    <span className="flex h-40 shrink-0 flex-col bg-gray-900 p-4 wrap-anywhere md:h-auto md:w-46 xl:w-50">
      <b className="line-clamp-2 text-heading-20 font-bold break-keep md:line-clamp-4 xl:line-clamp-6">
        {title}
      </b>
      <span className="mt-1 truncate text-body-14 text-white/85">
        {hostNickname}
      </span>
      <span className="mt-auto grid grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-2 md:grid-cols-[auto_minmax(0,1fr)] md:gap-y-3">
        {product && (
          <>
            <img
              src={product.imageUrl}
              alt=""
              className="size-12 rounded-md object-cover"
            />
            <span className="md:order-first md:col-span-2">
              <span className="block truncate text-body-14 text-white/85">
                {product.name}
              </span>
              <b className="block text-title-16 font-extrabold tabular-nums md:text-heading-20">
                {won(product.price)}
              </b>
            </span>
          </>
        )}
        <span className={`grid ${product ? "" : "col-span-full"}`}>
          {children}
        </span>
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
  // 고른 방송이 끝난 뒤에는 하나만 남아도 보여야 그 방송에 들어갈 수 있다.
  const hasOthers = broadcasts.some(({ id }) => id !== bigId);
  return (
    <div
      className={`flex shrink-0 flex-col lg:min-w-0 lg:flex-1 lg:rounded-xl lg:border lg:border-gray-200 ${hasOthers ? "" : "max-lg:hidden"}`}
    >
      <div className="hidden min-h-15 items-center justify-between border-b border-gray-200 pr-2 pl-4 lg:flex">
        <p className="flex gap-2 text-title-16 font-bold">
          방송 중
          <span className="text-brand-600 tabular-nums">
            {broadcasts.length}
          </span>
        </p>
        <Soon feature="R-207" shown>
          지난 방송
        </Soon>
      </div>
      <ul className="-mx-4 -my-1 flex gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:m-0 lg:min-h-0 lg:flex-1 lg:flex-col lg:gap-1 lg:overflow-y-auto lg:p-2 lg:[scrollbar-width:thin]">
        {broadcasts.map((broadcast) => (
          <li
            key={broadcast.id}
            className={`shrink-0 max-lg:w-70 ${broadcast.id === bigId ? "max-lg:hidden" : ""}`}
          >
            <Row
              broadcast={broadcast}
              isBig={broadcast.id === bigId}
              onPick={onPick}
            />
          </li>
        ))}
      </ul>
    </div>
  );
}

/** 컴퓨터에서 처음 누르면 큰 자리에 띄우고, 떠 있는 것을 누르면 들어간다. 휴대폰에서는 바로 들어간다. */
function Row({
  broadcast,
  isBig,
  onPick,
}: {
  broadcast: LiveBroadcast;
  isBig: boolean;
  onPick: (broadcast: LiveBroadcast) => void;
}) {
  const { id, title, hostNickname, product } = broadcast;
  const pick = (event: MouseEvent) => {
    const newTab = event.ctrlKey || event.metaKey || event.shiftKey;
    if (isBig || newTab || !matchMedia(BESIDE).matches) return;
    event.preventDefault();
    onPick(broadcast);
  };
  return (
    <Link
      to={`/broadcasts/${id}`}
      onClick={pick}
      aria-current={isBig || undefined}
      className={`flex h-20 items-center gap-3 rounded-lg p-2 hover:bg-gray-100 focus-visible:-outline-offset-2! max-lg:border max-lg:border-gray-200 aria-current:bg-brand-50 ${FOCUS}`}
    >
      {product ? (
        <img
          src={product.imageUrl}
          alt=""
          className="size-16 shrink-0 lg:max-xl:size-12 rounded-md bg-gray-100 object-cover"
        />
      ) : (
        <span className="size-16 shrink-0 lg:max-xl:size-12 rounded-md bg-gray-100" />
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
