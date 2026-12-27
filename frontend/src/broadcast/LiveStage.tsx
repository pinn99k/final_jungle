import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, type ReactNode, useEffect, useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { LiveCard } from "./LiveCard";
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
      className={`${LIVE_HEIGHT} relative flex flex-col gap-3 lg:flex-row lg:gap-5`}
    >
      {live ? (
        <BigCard key={live.id} broadcast={live} playing={big.picked} />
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

/** 사진은 방송 영상과 같은 16:9이고, 글자는 그 아래(중간 너비에서는 옆)에 둔다. */
const BIG =
  "flex min-h-0 flex-1 flex-col overflow-hidden rounded-xl bg-gray-900 text-white md:max-lg:flex-row lg:w-112 lg:flex-none";
const PHOTO =
  "size-full object-cover transition duration-200 starting:opacity-0";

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
      <Screen>
        {product && (
          <img
            src={product.imageUrl}
            alt=""
            className={`${PHOTO} motion-safe:group-hover:scale-103`}
          />
        )}
        {playing && <Preview id={id} />}
        <span className="absolute top-3 left-3 md:top-4 md:left-4">
          <Badges onAir />
        </span>
      </Screen>
      <Words broadcast={broadcast}>
        {/* 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="flex min-h-12 shrink-0 items-center rounded-lg bg-brand-600 px-5 text-body-15 font-bold">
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
        {broadcast.product && (
          <img
            src={broadcast.product.imageUrl}
            alt=""
            className={`${PHOTO} opacity-40 grayscale`}
          />
        )}
        <p
          role="status"
          className="absolute top-3 left-3 rounded-sm bg-white px-2 text-caption-12 leading-6 font-bold text-gray-900 md:top-4 md:left-4"
        >
          방송이 끝났어요
        </p>
      </Screen>
      <Words broadcast={broadcast}>
        <span className="text-right text-body-14 break-keep text-white/85">
          목록에서 다른 방송을 골라 보세요
        </span>
      </Words>
    </div>
  );
}

function Screen({ children }: { children: ReactNode }) {
  return (
    <span className="relative block min-h-0 min-w-0 flex-1 overflow-hidden">
      {children}
    </span>
  );
}

/** 제목이 한 줄이든 두 줄이든 높이가 같다. 고를 때마다 사진과 버튼이 움직이지 않게 하려는 것이다. */
function Words({
  broadcast: { title, hostNickname, product },
  children,
}: {
  broadcast: LiveBroadcast;
  children: ReactNode;
}) {
  return (
    <span className="flex h-40 min-w-0 shrink-0 flex-col p-4 wrap-anywhere md:max-lg:h-auto md:max-lg:w-1/2 lg:h-49 lg:p-5">
      <b className="line-clamp-2 text-heading-20 font-bold break-keep lg:text-heading-24">
        {title}
      </b>
      <span className="mt-1 truncate text-body-14 text-white/85">
        {hostNickname}
      </span>
      <span className="mt-auto flex items-center justify-between gap-3">
        <span className="min-w-0">
          {product && (
            <>
              <span className="block truncate text-body-14 text-white/85">
                {product.name}
              </span>
              <b className="block text-heading-20 font-extrabold tabular-nums">
                {won(product.price)}
              </b>
            </>
          )}
        </span>
        {children}
      </span>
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
    <LivePlayer preview url={broadcast.playbackUrl} muted onMute={() => {}} />
  );
}

/**
 * 방송을 늘어놓은 목록. 컴퓨터에서 처음 누르면 큰 자리에 띄우고, 떠 있는 것을 누르면 들어간다. 휴대폰에서는 바로
 * 들어간다.
 */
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
  const pick = (event: MouseEvent, broadcast: LiveBroadcast) => {
    const newTab = event.ctrlKey || event.metaKey || event.shiftKey;
    if (broadcast.id === bigId || newTab || !matchMedia(BESIDE).matches) return;
    event.preventDefault();
    onPick(broadcast);
  };
  return (
    <div
      className={`flex min-w-0 shrink-0 flex-col gap-1 lg:flex-1 ${broadcasts.length === 1 ? "max-lg:hidden" : ""}`}
    >
      <div className="hidden min-h-11 items-center justify-between lg:flex">
        <p className="flex gap-2 text-heading-20 font-bold">
          방송 중
          <span className="text-brand-600 tabular-nums">
            {broadcasts.length}
          </span>
        </p>
        <Soon feature="R-207">지난 방송</Soon>
      </div>
      <ul className="-mx-4 -my-1 flex gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:max-lg:-mx-8 md:max-lg:px-8 lg:-mx-1 lg:-mt-1 lg:mb-0 lg:grid lg:min-h-0 lg:flex-1 lg:auto-rows-max lg:grid-cols-3 lg:gap-4 lg:overflow-y-auto lg:p-1 lg:[scrollbar-width:thin]">
        {broadcasts.map((broadcast) => (
          <li
            key={broadcast.id}
            className={`shrink-0 max-lg:w-40 ${broadcast.id === bigId ? "max-lg:hidden" : ""}`}
          >
            <LiveCard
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
