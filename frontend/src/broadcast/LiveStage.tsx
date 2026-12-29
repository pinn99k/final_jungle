import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, useState } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { comma } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { demoChannels } from "./demoChannels";
import { BroadcastThumbnail, Poster } from "./Poster";
import { PlayMark, Preview } from "./Preview";
import { LiveStamp } from "./ShowCover";
import {
  BESIDE,
  EnterMark,
  FULL_LIST,
  STAGE_CARD,
  STAGE_ROW,
  StageArrows,
  StageFrame,
  StagePanel,
  StageProduct,
  StageRow,
  StageScreen,
} from "./StageParts";

type Big = {
  broadcast: LiveBroadcast;
  /** 직접 고른 것인가. 처음부터 떠 있던 것이면 false. */
  picked: boolean;
};

/** 직접 고른 방송. 들어갔다 뒤로 와도 그대로 크게 있게 한다. */
let lastPick: number | undefined;

/** 하나를 크게 보인다. 컴퓨터에서는 옆의 목록에서, 휴대폰에서는 화살표로 큰 방송을 바꾼다. */
export function LiveStage({
  broadcasts,
  outdated,
}: {
  broadcasts: LiveBroadcast[];
  /** 새로 읽지 못해 이미 끝난 방송이 있을 수 있다. */
  outdated: boolean;
}) {
  const [big, setBig] = useState<Big>(() => {
    const back = broadcasts.find(({ id }) => id === lastPick);
    // 보고 나온 방송이 그사이 끝났으면 끝났다는 안내 대신 첫 방송을 띄운다.
    return { broadcast: back ?? broadcasts[0], picked: false };
  });
  const pick = (broadcast: LiveBroadcast) => {
    lastPick = broadcast.id;
    setBig({ broadcast, picked: true });
  };
  const at = broadcasts.findIndex(({ id }) => id === big.broadcast.id);
  const live = broadcasts[at];
  const step = (by: number) => {
    pick(broadcasts[(at + by + broadcasts.length) % broadcasts.length]);
  };
  // 보는 사이에 새 방송이 켜져도 큰 방송은 끝날 때까지 바꾸지 않는다. 직접 고른 것은 끝나도 두고 끝났다고 알린다.
  if (!live && !big.picked) {
    setBig({ broadcast: broadcasts[0], picked: false });
  }
  return (
    <StageFrame>
      <div className="relative">
        {live ? (
          <BigCard
            key={live.id}
            broadcast={live}
            position={at + 1}
            count={broadcasts.length}
          />
        ) : (
          <EndedCard broadcast={big.broadcast} />
        )}
        {live && broadcasts.length > 1 && (
          <>
            <span role="status" className="sr-only">
              {comma(broadcasts.length)}개 중 {comma(at + 1)}번째 방송,{" "}
              {live.title}
            </span>
            <StageArrows
              labels={["이전 방송 미리 보기", "다음 방송 미리 보기"]}
              onStep={step}
            />
          </>
        )}
        {outdated && (
          <p
            role="status"
            className="pointer-events-none absolute top-13 left-4 rounded-md bg-white/95 px-2 text-caption-12 leading-6 font-bold text-warning md:top-15 md:left-7"
          >
            방송 목록을 새로 불러오지 못했어요
          </p>
        )}
      </div>
      <List broadcasts={broadcasts} bigId={live?.id} onPick={pick} />
    </StageFrame>
  );
}

function BigCard({
  broadcast,
  position,
  count,
}: {
  broadcast: LiveBroadcast;
  position: number;
  count: number;
}) {
  const { id, title, hostNickname, startedAt, product } = broadcast;
  const { data: detail } = useQuery(broadcastQuery(id));
  return (
    <Link
      to={`/broadcasts/${id}`}
      viewTransition
      className={`group ${STAGE_CARD} max-md:focus-visible:-outline-offset-2! ${FOCUS}`}
    >
      <StageScreen
        title={title}
        byline={hostNickname}
        badge={
          <span className="absolute inset-x-4 top-4 z-10 flex items-center justify-between md:inset-x-7 md:top-6">
            <LiveStamp startedAt={startedAt} />
            {count > 1 && (
              <span
                aria-hidden="true"
                className="rounded-md bg-white/95 px-2 text-caption-12 leading-6 font-bold tabular-nums lg:hidden"
              >
                {comma(position)} / {comma(count)}
              </span>
            )}
          </span>
        }
      >
        <Poster
          image={product?.imageUrl}
          label={product ? "상품 사진" : "아직 영상이 없어요"}
        />
        {detail?.playbackUrl && (
          <>
            <Preview url={detail.playbackUrl}>
              <PlayMark />
              <span className="sr-only">미리보기가 끝났어요.</span>
            </Preview>
            <span
              role="status"
              className="preview-retry absolute right-4 bottom-4 hidden rounded-md bg-white/95 px-2 text-caption-12 leading-6 font-bold text-brand-600 min-[480px]:bottom-12"
            >
              영상 다시 연결 중
            </span>
          </>
        )}
      </StageScreen>
      <StageProduct product={product} image={product?.imageUrl}>
        <EnterMark />
      </StageProduct>
    </Link>
  );
}

/** 골라서 보던 방송이 끝났을 때. 말없이 다른 방송으로 바꾸면 고른 것이 사라진 까닭을 모른다. */
function EndedCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { title, hostNickname, product } = broadcast;
  return (
    <div className={STAGE_CARD}>
      <StageScreen title={title} byline={hostNickname}>
        <span className="stage-side">
          {product && (
            <BroadcastThumbnail
              image={product.imageUrl}
              className="size-full opacity-25 grayscale"
            />
          )}
          <p
            role="status"
            className="absolute inset-x-4 top-1/3 text-center text-heading-24 font-extrabold md:text-heading-28"
          >
            방송이 끝났어요
          </p>
        </span>
      </StageScreen>
      <StageProduct product={product} image={product?.imageUrl}>
        <span className="block text-body-14 font-semibold break-keep text-brand-600 max-md:max-w-28 max-md:text-right">
          목록에서 다른 방송을 골라 보세요
        </span>
      </StageProduct>
    </div>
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
  const demos = broadcasts.length < FULL_LIST ? demoChannels : [];
  const hasOthers = broadcasts.some(({ id }) => id !== bigId);
  return (
    <StagePanel
      title="방송 중"
      count={comma(broadcasts.length)}
      label="방송 목록"
    >
      {broadcasts.map((broadcast) => {
        const isBig = broadcast.id === bigId;
        return (
          <li
            key={broadcast.id}
            className={`shrink-0 snap-start max-lg:w-70 max-lg:max-w-[85%] ${isBig && (hasOthers || demos.length) ? "max-lg:hidden" : ""}`}
          >
            <Row broadcast={broadcast} isBig={isBig} onPick={onPick} />
          </li>
        );
      })}
      {/* 실제 방송과 섞이지 않게 목록을 따로 두고 줄마다 적는다. 자리는 위 목록에 이어진다 (docs/adr.md #305) */}
      {demos.length > 0 && (
        <li className="contents">
          <p
            id="stage-demos"
            className="flex shrink-0 snap-start items-center text-caption-13 font-bold text-gray-500 max-lg:w-9 lg:mt-3 lg:px-2 lg:pb-1"
          >
            모의 방송
          </p>
          <ul aria-labelledby="stage-demos" className="contents">
            {demos.map(({ id, headline, product }) => (
              <li
                key={id}
                className="shrink-0 snap-start max-lg:w-70 max-lg:max-w-[85%]"
              >
                <Link to={`/demo/live/${id}`} className={STAGE_ROW}>
                  <StageRow
                    image={product.image}
                    title={headline}
                    byline="모의 방송"
                    price={product.price}
                  />
                </Link>
              </li>
            ))}
          </ul>
        </li>
      )}
    </StagePanel>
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
      viewTransition={isBig}
      onClick={pick}
      aria-current={isBig || undefined}
      className={STAGE_ROW}
    >
      <StageRow
        image={product?.imageUrl}
        title={title}
        byline={hostNickname}
        price={product?.price}
      />
      <span className="sr-only max-lg:hidden">
        {isBig ? "방송 들어가기" : "방송 미리 보기"}
      </span>
    </Link>
  );
}
