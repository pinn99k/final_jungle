import { useEffect } from "react";
import { fetchLiveBroadcasts, type LiveBroadcast } from "../api/broadcasts";
import { Link } from "../app/router";
import { won } from "../ui/format";
import { Notice } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

const REFRESH_MS = 10_000;

/** 방송 중인 방송 목록. 새로 켠 방송이 나타나고 끝난 방송이 빠지도록 열어 둔 동안 다시 읽는다. */
export function LiveBroadcasts() {
  const { data: broadcasts, error, reload } = useLoad(fetchLiveBroadcasts);

  useEffect(() => {
    // 답을 받은 뒤부터 센다. 서버가 느릴 때 앞의 답을 버리고 계속 다시 묻지 않게 한다.
    if (!broadcasts && !error) return;
    const refresh = () => {
      if (!document.hidden) reload();
    };
    const timer = setTimeout(refresh, REFRESH_MS);
    // 가려 둔 동안에는 묻지 않고, 다시 보는 순간 바로 읽는다.
    document.addEventListener("visibilitychange", refresh);
    return () => {
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", refresh);
    };
  }, [broadcasts, error, reload]);

  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="mb-3 text-lg font-bold">
        방송 중
      </h2>
      {broadcasts && error && (
        <p role="status" className="mb-3 text-sm text-amber-700">
          새로 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
        </p>
      )}
      <List broadcasts={broadcasts} />
      {!broadcasts && error && (
        <Notice onRetry={reload}>{error.message}</Notice>
      )}
      {!broadcasts && !error && <Notice>불러오는 중</Notice>}
    </section>
  );
}

function List({ broadcasts }: { broadcasts?: LiveBroadcast[] }) {
  if (!broadcasts) return null;
  if (broadcasts.length === 0) {
    return <Notice>지금 방송 중인 방송이 없어요.</Notice>;
  }
  return (
    <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      {broadcasts.map((broadcast) => (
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
      className="flex h-full gap-3 rounded-lg border border-neutral-200 bg-white p-3"
    >
      {product && (
        <img
          src={product.imageUrl}
          alt=""
          className="size-24 shrink-0 rounded-md bg-neutral-100 object-cover"
        />
      )}
      <span className="min-w-0 wrap-anywhere">
        <b className="block">{title}</b>
        <span className="block text-sm text-neutral-600">{hostNickname}</span>
        {product && (
          <>
            <span className="mt-2 block text-sm">{product.name}</span>
            <b className="block">{won(product.price)}</b>
          </>
        )}
      </span>
    </Link>
  );
}
