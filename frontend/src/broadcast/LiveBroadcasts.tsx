import { useQuery } from "@tanstack/react-query";
import { type MouseEvent, type ReactNode, useEffect, useState } from "react";
import { useSearchParams } from "react-router";
import { liveBroadcastsQuery } from "../api/queries";
import { Notice } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { Categories } from "./Categories";
import { LiveStage } from "./LiveStage";
import { LIVE_HEIGHT } from "./liveHeight";

const REFRESH_MS = 10_000;
const CATEGORY = "category";

/** 첫 화면 맨 위의 방송 자리와 카테고리. 새로 켠 방송이 나타나고 끝난 방송이 빠지도록 열어 둔 동안 다시 읽는다. */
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
  const shown = broadcasts?.filter(
    ({ categories }) => category === null || categories.includes(category),
  );
  // 고를 때마다 방문 기록을 쌓으면 뒤로 가기를 여러 번 눌러야 첫 화면을 벗어난다.
  const select = (name: string | null) =>
    setParams(name === null ? {} : { [CATEGORY]: name }, {
      replace: true,
      preventScrollReset: true,
    });

  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="sr-only">
        방송 중
      </h2>
      {shown && shown.length > 0 ? (
        <LiveStage
          // 카테고리를 바꾸면 그 카테고리의 첫 방송부터 다시 보인다.
          key={category}
          broadcasts={shown}
          outdated={error !== null}
        />
      ) : (
        <Empty>
          {shown ? (
            <None category={category} />
          ) : error ? (
            <Notice onRetry={refetch}>{error.message}</Notice>
          ) : (
            <p role="status">불러오는 중</p>
          )}
        </Empty>
      )}
      <Categories selected={category} onSelect={select} />
    </section>
  );
}

function Empty({ children }: { children: ReactNode }) {
  return (
    <div
      className={`${LIVE_HEIGHT} flex items-center justify-center rounded-xl bg-gray-100 text-body-14`}
    >
      {children}
    </div>
  );
}

function None({ category }: { category: string | null }) {
  if (category === null) {
    return (
      <Notice action={<Soon feature="R-207">지난 방송</Soon>}>
        지금 방송 중인 방송이 없어요.
      </Notice>
    );
  }
  return (
    <Notice>
      {/* 고른 이름은 주소에서 오므로 아주 길 수도 있다. */}
      <span className="wrap-anywhere text-gray-900">
        {`지금 '${category}' 방송이 없어요. '전체'를 누르면 다른 방송이 보여요.`}
      </span>
    </Notice>
  );
}
