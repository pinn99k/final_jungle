import { useQuery } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { liveBroadcastsQuery } from "../api/queries";
import { won } from "../ui/format";
import { Badges } from "../ui/Badges";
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
      <h2 id="live-broadcasts" className="mb-6 text-heading-24 font-bold">
        방송 중
      </h2>
      {broadcasts && error && (
        <p role="status" className="mb-4 text-body-14 text-warning">
          새로 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
        </p>
      )}
      {broadcasts && (
        <>
          <Categories
            broadcasts={broadcasts}
            selected={category}
            onSelect={select}
          />
          <List broadcasts={broadcasts} category={category} />
        </>
      )}
      {!broadcasts && error && (
        <Notice onRetry={refetch}>{error.message}</Notice>
      )}
      {!broadcasts && !error && <Notice>불러오는 중</Notice>}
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
  if (shown.length === 0) {
    return (
      <Notice>
        {/* 고른 이름은 주소에서 오므로 아주 길 수도 있다. */}
        <span className="wrap-anywhere">
          {broadcasts.length === 0
            ? "지금 방송 중인 방송이 없어요."
            : `지금 '${category}' 방송이 없어요. '전체'를 누르면 다른 방송이 보여요.`}
        </span>
      </Notice>
    );
  }
  return (
    <ul className="grid grid-cols-1 gap-5 md:grid-cols-2 lg:grid-cols-3">
      {shown.map((broadcast) => (
        <li key={broadcast.id}>
          <Card broadcast={broadcast} />
        </li>
      ))}
    </ul>
  );
}

function Card({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`block h-full border border-gray-200 bg-white hover:bg-gray-100 ${FOCUS}`}
    >
      {/* 방송 대표 사진이 아직 없어 상품 사진을 자르지 않고 넣는다. 상품이 없어도 카드 높이가 같게 자리를 둔다. */}
      <span className="block aspect-video bg-gray-100">
        {product && (
          <img
            src={product.imageUrl}
            alt=""
            className="size-full object-contain"
          />
        )}
      </span>
      <span className="block p-4 wrap-anywhere">
        <Badges onAir />
        <b className="mt-2 line-clamp-2 text-title-16">{title}</b>
        <span className="block text-body-14 text-gray-500">{hostNickname}</span>
        {product && (
          <span className="mt-3 flex items-baseline gap-2 text-body-15">
            <span className="min-w-0 truncate">{product.name}</span>
            <b className="shrink-0 tabular-nums">{won(product.price)}</b>
          </span>
        )}
      </span>
    </Link>
  );
}
