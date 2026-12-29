import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { EndForm } from "../admin/EndForm";
import type {
  EndedBroadcast,
  EndedBroadcasts,
  WarningRecord,
} from "../api/admin";
import type { EndReason, LiveBroadcast, ReleasedBy } from "../api/broadcasts";
import {
  endedBroadcastsQuery,
  liveBroadcastsQuery,
  warningRecordsQuery,
} from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { RoleOnly } from "../auth/RoleOnly";
import { koreanTime } from "../ui/format";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 가려 둔 동안에는 묻지 않고, 다시 보는 순간 바로 읽는다. */
const KEEP_FRESH = {
  refetchInterval: 10_000,
  refetchOnWindowFocus: true,
  refetchOnReconnect: true,
};

const END_REASON: Record<EndReason, string> = {
  HOST: "진행한 사람이 끝냄",
  OPERATOR: "운영자가 끝냄",
  TIME_LIMIT: "시간이 지나 저절로 끝남",
};

const KIND: Record<WarningRecord["kind"], string> = { PROFANITY: "비속어" };

const RELEASED: Record<ReleasedBy, string> = {
  CORRECTED: "바로잡아서 풀림",
  HOST: "쇼호스트가 직접 풂",
  LOST: "말을 들을 수 없어 저절로 풀림",
  ENDED: "방송이 끝남",
};

/** 운영자가 방송을 끝내고, 끝난 방송과 이유, 걸린 말을 보는 화면. */
export function AdminPage() {
  return (
    <RoleOnly role="ADMIN" name="운영자">
      <PageTitle>운영</PageTitle>
      <Live />
      <Ended />
    </RoleOnly>
  );
}

function Live() {
  const query = useQuery({ ...liveBroadcastsQuery, ...KEEP_FRESH });
  // 적는 동안 다른 사람이 끝내면 목록에서 빠진다. 적던 칸은 남아 있게 목록 밖에 둔다.
  const [ending, setEnding] = useState<LiveBroadcast>();
  const [result, setResult] = useState<string>();

  return (
    <section aria-labelledby="live" className="mb-8">
      <h2 id="live" className="mb-3 text-heading-20 font-bold">
        방송 중
      </h2>
      <p role="status" className={result && "mb-3"}>
        {result}
      </p>
      {ending && (
        <EndForm
          broadcast={ending}
          onClose={(message) => {
            setResult(message);
            setEnding(undefined);
          }}
        />
      )}
      <Loading query={query} />
      {query.data?.length === 0 && (
        <Notice>지금 방송 중인 방송이 없어요.</Notice>
      )}
      <ul className="grid gap-2">
        {query.data?.map((broadcast) => (
          <li
            key={broadcast.id}
            className="flex flex-wrap items-center gap-2 border border-gray-200 bg-white p-4"
          >
            <div className="mr-auto min-w-0 wrap-anywhere">
              <b className="block text-title-16">{broadcast.title}</b>
              <span className="text-caption-13 text-gray-500">
                {broadcast.hostNickname} · {koreanTime(broadcast.startedAt)}에
                켬
              </span>
              <Warnings broadcastId={broadcast.id} />
            </div>
            <LinkButton to={`/broadcasts/${broadcast.id}`}>
              방송 보기
            </LinkButton>
            <Button
              tone="plain"
              disabled={ending !== undefined}
              onClick={() => {
                setResult(undefined);
                setEnding(broadcast);
              }}
            >
              방송 끝내기
            </Button>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Ended() {
  const query = useQuery({ ...endedBroadcastsQuery, ...KEEP_FRESH });

  return (
    <section aria-labelledby="ended">
      <h2 id="ended" className="mb-3 text-heading-20 font-bold">
        끝난 방송
      </h2>
      <Loading query={query} />
      {query.data && <EndedList ended={query.data} />}
    </section>
  );
}

function EndedList({ ended }: { ended: EndedBroadcasts }) {
  if (ended === "UNAUTHORIZED") {
    return (
      <div className="text-center">
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LoginLink />
      </div>
    );
  }
  if (ended === "FORBIDDEN") {
    return <Notice>운영자만 볼 수 있는 화면이에요.</Notice>;
  }
  if (ended.length === 0) return <Notice>끝난 방송이 없어요.</Notice>;
  return (
    <ul className="grid gap-2">
      {ended.map((broadcast) => (
        <EndedItem key={broadcast.id} broadcast={broadcast} />
      ))}
    </ul>
  );
}

function EndedItem({ broadcast }: { broadcast: EndedBroadcast }) {
  const { id, title, endedAt, endReason, endNote } = broadcast;
  return (
    <li className="border border-gray-200 bg-white p-4 wrap-anywhere">
      <b className="block text-title-16">{title}</b>
      <span className="text-caption-13 text-gray-500">
        {koreanTime(endedAt)} · {END_REASON[endReason]}
      </span>
      {endNote && <p className="mt-1 text-body-14">이유: {endNote}</p>}
      <Warnings broadcastId={id} />
    </li>
  );
}

/** 이 방송에서 소리를 끄게 한 말. 쇼호스트가 직접 푼 것이 잦으면 운영자가 방송을 끝낼지 정한다. */
function Warnings({ broadcastId }: { broadcastId: number }) {
  const { data, error } = useQuery({ ...warningRecordsQuery, ...KEEP_FRESH });
  if (!data && error) {
    return (
      <p role="status" className="mt-1 text-body-14 text-warning">
        걸린 말을 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
      </p>
    );
  }
  const mine = Array.isArray(data)
    ? data.filter((each) => each.broadcastId === broadcastId)
    : [];
  if (mine.length === 0) return null;
  return (
    <details className="mt-1 text-body-14">
      <summary className={`min-h-11 cursor-pointer py-2.5 ${FOCUS}`}>
        걸린 말 {mine.length}번
        {mine.some((each) => !each.releasedAt) && (
          <b className="ml-2 text-danger">지금 소리가 꺼져 있어요</b>
        )}
      </summary>
      <ul className="grid gap-1">
        {mine.map((each, index) => (
          <li key={index}>
            {koreanTime(each.spokenAt)} · {KIND[each.kind]} “{each.word}” ·{" "}
            {each.releasedAt && each.releasedBy
              ? `${koreanTime(each.releasedAt)}에 ${RELEASED[each.releasedBy]}`
              : "아직 풀리지 않음"}
          </li>
        ))}
      </ul>
    </details>
  );
}

type Query = {
  data: unknown;
  error: { message: string } | null;
  refetch: () => void;
};

/** 읽는 중이거나 읽지 못했다고 알린다. 앞서 읽은 것이 있으면 그것을 두고 알린다. */
function Loading({ query: { data, error, refetch } }: { query: Query }) {
  if (data && error) {
    return (
      <p role="status" className="mb-3 text-body-14 text-warning">
        새로 불러오지 못했어요. 잠시 뒤 다시 해 볼게요
      </p>
    );
  }
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  return data ? null : <Notice>불러오는 중</Notice>;
}
