import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, type ReactNode, useEffect, useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { LivePlayer } from "./LivePlayer";
import { LIVE_HEIGHT } from "./liveHeight";

/** 목록이 큰 자리의 옆에 놓이는 너비. Tailwind의 lg와 같다. */
const BESIDE = "(width >= 64rem)";
/** 미리 보는 사람마다 영상 요금이 나가므로, 켜 두고 떠나도 이만큼만 튼다. */
const PREVIEW_MS = 30_000;

type Big = {
  broadcast: LiveBroadcast;
  /** 목록에서 눌러 고른 것인가. 처음부터 떠 있던 것이면 false. */
  picked: boolean;
};

/** 하나를 크게 보인다. 컴퓨터에서는 옆의 목록에서 고르고, 휴대폰에서는 아래에 나머지를 늘어놓는다. */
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
    <div
      className={`${LIVE_HEIGHT} relative flex flex-col gap-3 lg:flex-row lg:gap-4`}
    >
      {live ? (
        <BigCard key={live.id} broadcast={live} playing={big.picked} />
      ) : (
        <EndedCard broadcast={big.broadcast} />
      )}
      {outdated && (
        <p
          role="status"
          className="absolute top-16 left-4 rounded-sm bg-black/70 px-2 text-caption-12 leading-6 text-white md:left-6"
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

const BIG =
  "relative flex min-h-0 min-w-0 flex-1 flex-col justify-end overflow-hidden rounded-xl bg-gray-900 text-white";
/** 컴퓨터에서는 자리가 넓어 정사각 사진이 많이 잘리므로 오른쪽 절반에만 둔다. */
const PHOTO =
  "absolute inset-0 size-full object-cover md:left-1/2 md:w-1/2 transition duration-200 starting:opacity-0";
/** 휴대폰에서는 글자가 사진 위에 오므로 아래쪽만 어둡게 한다. */
const SHADE =
  "absolute inset-0 bg-linear-to-t from-black/85 via-black/60 via-55% to-transparent to-85% md:hidden";

function BigCard({
  broadcast,
  playing,
}: {
  broadcast: LiveBroadcast;
  playing: boolean;
}) {
  const { id, product } = broadcast;
  return (
    <Link to={`/broadcasts/${id}`} className={`group ${BIG} ${FOCUS}`}>
      {product && (
        <img
          src={product.imageUrl}
          alt=""
          className={`${PHOTO} motion-safe:group-hover:scale-103`}
        />
      )}
      {playing && <Preview id={id} />}
      <span className={SHADE} />
      <span className="absolute top-4 left-4 md:top-6 md:left-6">
        <Badges onAir />
      </span>
      <Words broadcast={broadcast}>
        {/* 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="flex min-h-12 items-center justify-center rounded-lg bg-brand-600 px-6 text-body-15 font-bold md:inline-flex">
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
      {broadcast.product && (
        <img
          src={broadcast.product.imageUrl}
          alt=""
          className={`${PHOTO} opacity-40 grayscale`}
        />
      )}
      <span className={SHADE} />
      <p
        role="status"
        className="absolute top-4 left-4 rounded-sm bg-white px-2 text-caption-12 leading-6 font-bold text-gray-900 md:top-6 md:left-6"
      >
        방송이 끝났어요
      </p>
      <Words broadcast={broadcast}>
        <span className="flex min-h-12 items-center text-body-15 text-white/85">
          목록에서 다른 방송을 골라 보세요
        </span>
      </Words>
    </div>
  );
}

function Words({
  broadcast: { title, hostNickname, product },
  children,
}: {
  broadcast: LiveBroadcast;
  children: ReactNode;
}) {
  return (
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
      <span className="mt-4 block">{children}</span>
    </span>
  );
}

/** 고른 방송을 소리 없이 잠깐 튼다. 영상이 없거나 나오기 전에는 아래의 사진이 보인다. */
function Preview({ id }: { id: number }) {
  const { data: broadcast } = useQuery(broadcastQuery(id));
  const [over, setOver] = useState(false);
  useEffect(() => {
    const timer = setTimeout(() => setOver(true), PREVIEW_MS);
    return () => clearTimeout(timer);
  }, []);

  if (over || !broadcast?.playbackUrl) return null;
  return (
    <>
      <LivePlayer preview url={broadcast.playbackUrl} muted onMute={() => {}} />
      {/* 영상은 카드 전체에 깔리므로 글자가 있는 왼쪽을 어둡게 한다. */}
      <span className="absolute inset-0 bg-linear-to-r from-black/85 to-transparent to-75% opacity-0 transition-opacity duration-300 peer-data-[state=playing]:opacity-100" />
    </>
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
  return (
    <div
      className={`flex shrink-0 flex-col lg:w-90 lg:rounded-xl lg:border lg:border-gray-200 ${broadcasts.length === 1 ? "max-lg:hidden" : ""}`}
    >
      <div className="hidden min-h-15 items-center justify-between border-b border-gray-200 pr-2 pl-4 lg:flex">
        <p className="flex gap-2 text-title-16 font-bold">
          방송 중
          <span className="text-brand-600 tabular-nums">
            {broadcasts.length}
          </span>
        </p>
        <Soon feature="R-207">지난 방송</Soon>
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
          className="size-16 shrink-0 rounded-md bg-gray-100 object-cover"
        />
      ) : (
        <span className="size-16 shrink-0 rounded-md bg-gray-100" />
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
