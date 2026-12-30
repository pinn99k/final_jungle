import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import type { LiveBroadcast } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { FeaturedShows } from "./home/FeaturedShows";
import { Poster } from "./Poster";
import { PlayMark, Preview } from "./Preview";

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
    const next =
      at < 0
        ? by === 1
          ? 0
          : broadcasts.length - 1
        : (at + by + broadcasts.length) % broadcasts.length;
    pick(broadcasts[next]);
  };
  // 보는 사이에 새 방송이 켜져도 큰 방송은 끝날 때까지 바꾸지 않는다. 직접 고른 것은 끝나도 두고 끝났다고 알린다.
  if (!live && !big.picked) {
    setBig({ broadcast: broadcasts[0], picked: false });
  }
  return (
    <FeaturedShows
      mode="live"
      channel={live ?? big.broadcast}
      ended={!live}
      channels={broadcasts}
      onPick={pick}
      onStep={step}
      outdated={outdated}
    >
      {live && <LiveMedia key={live.id} broadcast={live} />}
    </FeaturedShows>
  );
}

function LiveMedia({
  broadcast: { id, product },
}: {
  broadcast: LiveBroadcast;
}) {
  const { data: detail } = useQuery(broadcastQuery(id));
  return (
    <>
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
    </>
  );
}
