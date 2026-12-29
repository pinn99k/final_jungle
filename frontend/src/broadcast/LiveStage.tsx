import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, type ReactNode, useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { LiveStamp } from "./ShowCover";
import presenter from "./presenter.webp";
import { usePhotoTone } from "../products/usePhotoTone";
import { won } from "../ui/format";
import { NextIcon, PlayIcon, PrevIcon, UserIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { HostAndPrice } from "./HostAndPrice";
import { Poster } from "./Poster";
import { LIVE_HEIGHT } from "./liveHeight";
import { PlayMark, Preview } from "./Preview";
import storefront from "./salgu.webp";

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
}: {
  broadcasts: LiveBroadcast[];
  /** 새로 읽지 못해 이미 끝난 방송이 있을 수 있다. */
  outdated: boolean;
}) {
  const [big, setBig] = useState<Big>({
    broadcast: broadcasts[0],
    picked: false,
  });
  const at = broadcasts.findIndex(({ id }) => id === big.broadcast.id);
  const live = broadcasts[at];
  const step = (by: number) => {
    const next = (at + by + broadcasts.length) % broadcasts.length;
    setBig({ broadcast: broadcasts[next], picked: true });
  };
  // 보는 사이에 새 방송이 켜져도 큰 방송은 끝날 때까지 바꾸지 않는다. 직접 고른 것은 끝나도 두고 끝났다고 알린다.
  if (!live && !big.picked) {
    setBig({ broadcast: broadcasts[0], picked: false });
  }
  return (
    <div
      className={`${LIVE_HEIGHT} relative flex flex-col gap-3 lg:flex-row lg:gap-4`}
    >
      {live ? (
        <BigCard key={live.id} broadcast={live} />
      ) : (
        <EndedCard broadcast={big.broadcast} />
      )}
      {live && broadcasts.length > 1 && (
        <div className="spotlight-controls pointer-events-none absolute inset-x-2 top-15 min-[480px]:top-22 items-center justify-between">
          <span className="sr-only" aria-live="polite" aria-atomic="true">
            {broadcasts.length}개 중 {at + 1}번째 방송, {live.title}
          </span>
          {([-1, 1] as const).map((by) => (
            <button
              key={by}
              type="button"
              aria-label={
                by === -1 ? "이전 방송 미리 보기" : "다음 방송 미리 보기"
              }
              onClick={() => step(by)}
              className={`pointer-events-auto grid size-11 place-items-center rounded-full bg-white/85 text-gray-900 ring-1 ring-gray-900/5 active:bg-brand-50 motion-safe:active:scale-95 ${FOCUS}`}
            >
              {by === -1 ? (
                <PrevIcon className="size-5" />
              ) : (
                <NextIcon className="size-5" />
              )}
            </button>
          ))}
        </div>
      )}
      {outdated && (
        <p
          role="status"
          className="absolute top-11 left-3 rounded-md bg-white/95 px-2 text-caption-12 leading-6 font-bold text-brand-600 md:top-12 md:left-4"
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
  "flex min-h-0 flex-1 flex-col min-w-0 overflow-hidden rounded-2xl bg-brand-50 text-gray-900 md:flex-row lg:flex-none";

function BigCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id } = broadcast;
  const { tone, samplePhoto } = usePhotoTone(broadcast.product?.imageUrl);
  const { data: detail } = useQuery(broadcastQuery(id));
  const spotlight = broadcast.product && !detail?.playbackUrl;
  return (
    <Link
      data-palette={tone}
      to={`/broadcasts/${id}`}
      className={`group relative photo-panel ${spotlight ? "spotlight" : ""} ${BIG} ${FOCUS}`}
    >
      <Screen>
        <Poster
          onPhoto={samplePhoto}
          image={broadcast.product?.imageUrl}
          label={broadcast.product ? "상품 사진" : "아직 영상이 없어요"}
        />
        {detail?.playbackUrl && (
          <Preview url={detail.playbackUrl}>
            <PlayMark />
          </Preview>
        )}
        <span className="absolute top-3 left-3 md:top-4 md:left-4">
          <LiveStamp startedAt={broadcast.startedAt} />
        </span>
      </Screen>
      {spotlight && (
        <img
          src={presenter}
          width="464"
          height="464"
          className="spotlight-host pointer-events-none"
          alt=""
        />
      )}
      <Words broadcast={broadcast}>
        {/* 카드 전체가 링크다. 누를 수 있다는 것을 알리는 모양일 뿐이다. */}
        <span className="flex min-h-12 items-center justify-center gap-2 rounded-xl salgu-action bg-action px-3 text-body-14 font-bold whitespace-nowrap text-white group-hover:bg-action-strong motion-safe:transition-colors min-[370px]:text-body-15 md:px-2">
          <PlayIcon className="hidden size-4 min-[370px]:block" /> 방송 들어가기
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
            className="size-full object-cover opacity-50 grayscale"
          />
        )}
        <p
          role="status"
          className="absolute top-3 left-3 rounded-sm bg-white/95 px-2 text-caption-12 leading-6 font-bold text-brand-600 md:top-4 md:left-4"
        >
          방송이 끝났어요
        </p>
      </Screen>
      <Words broadcast={broadcast}>
        <span className="text-body-14 break-keep text-gray-900 max-md:text-right">
          목록에서 다른 방송을 골라 보세요
        </span>
      </Words>
    </div>
  );
}

/** 영상이 나오기 전에는 상품 사진을 보인다. 높이는 liveHeight.ts와 같다. 부모가 늘려 준 높이만으로는 사파리가 16:9의 너비를 정하지 못한다. */
function Screen({ children }: { children: ReactNode }) {
  return (
    <span className="salgu-preview relative block min-h-0 min-w-0 flex-1 overflow-hidden bg-brand-50 lg:aspect-video lg:h-74 lg:flex-none xl:h-92">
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
    <span className="live-words flex h-37 shrink-0 flex-col px-4 py-2.5 wrap-anywhere min-[480px]:h-40 min-[480px]:py-4 md:h-auto md:w-52 xl:w-56 xl:p-5">
      <b className="live-name line-clamp-2 text-heading-20 font-extrabold text-pretty break-keep md:line-clamp-3 xl:line-clamp-4 xl:text-heading-24">
        {title}
      </b>
      <span className="mt-1 flex min-w-0 items-center gap-1.5 text-caption-13 font-semibold md:mt-2">
        <UserIcon className="size-4" />{" "}
        <span className="truncate">{hostNickname}</span>
      </span>
      <span className="live-entry mt-auto grid grid-cols-[minmax(0,1fr)_auto] items-center gap-2 min-[400px]:grid-cols-[auto_minmax(0,1fr)_auto] md:grid-cols-1 md:gap-y-3">
        {product && (
          <>
            <img
              src={product.imageUrl}
              alt=""
              className="hidden size-12 rounded-md object-cover min-[400px]:max-md:block"
            />
            <span className="min-w-0">
              <span className="live-price block truncate text-caption-13 font-medium md:text-body-14 xl:line-clamp-2 xl:whitespace-normal">
                {product.name}
              </span>
              <b className="mt-0.5 block text-body-15 font-extrabold tabular-nums min-[370px]:text-title-16 md:text-heading-20 xl:text-heading-24">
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
      className={`flex shrink-0 flex-col lg:min-w-0 lg:flex-1 ${hasOthers ? "" : "max-lg:hidden"}`}
    >
      <div className="hidden min-h-14 items-center justify-between px-1 pb-2 lg:flex">
        <p className="flex gap-2 text-heading-20 font-extrabold">
          방송 중
          <span className="text-signal tabular-nums">{broadcasts.length}</span>
        </p>
        <Soon feature="R-207">지난 방송</Soon>
      </div>
      <ul className="-mx-4 -my-1 flex gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] lg:m-0 lg:min-h-0 lg:flex-1 lg:flex-col lg:gap-1 lg:overflow-x-hidden lg:overflow-y-auto lg:pr-1 lg:pl-0 lg:[scrollbar-width:thin]">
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
  const { id, title, product } = broadcast;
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
      className={`flex h-20 items-center gap-3 rounded-lg p-2 lg:max-xl:gap-2 lg:max-xl:px-1.5 hover:bg-gray-100 motion-safe:transition-colors focus-visible:-outline-offset-2! max-lg:border max-lg:border-gray-200 aria-current:bg-brand-50 ${FOCUS}`}
    >
      <img
        src={product?.imageUrl ?? storefront}
        alt=""
        loading="lazy"
        className={`size-16 shrink-0 rounded-lg lg:max-xl:size-12 ${product ? "bg-gray-100 object-cover" : "bg-brand-50 object-contain"}`}
      />
      <span className="flex min-w-0 flex-1 flex-col gap-1">
        <b className="line-clamp-2 text-body-14 font-bold break-keep wrap-anywhere">
          {title}
        </b>
        <HostAndPrice broadcast={broadcast} selected={isBig} />
      </span>
    </Link>
  );
}
