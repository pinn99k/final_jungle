import { useQuery } from "@tanstack/react-query";
import { foundBroadcastsQuery } from "../api/queries";
import type { FoundBroadcast, Said } from "../api/search";
import { LiveRow } from "../broadcast/LiveRow";
import { LinkButton, Notice } from "../ui/parts";
import { useOnAir } from "./useOnAir";

const SECTIONS = [
  { status: "LIVE" },
  { status: "SCHEDULED", title: "곧 시작할 방송" },
  { status: "ENDED", title: "지난 방송" },
];

/** 손님이 한 말에 맞는 방송. 방송 중, 곧 시작할 방송, 지난 방송으로 나눈다. */
export function FoundBroadcasts({ said }: { said: Said }) {
  return (
    <Found said={said} empty="이 말에 맞는 방송이 없어요.">
      {(broadcasts) =>
        SECTIONS.map(({ status, title }) => ({
          title,
          broadcasts: broadcasts.filter((each) => each.status === status),
        }))
      }
    </Found>
  );
}

/** 맞는 방송을 진행한 쇼호스트와 그 방송. 쇼호스트만 따로 보는 화면은 아직 없어 방송으로 들어간다. */
export function FoundHosts({ said }: { said: Said }) {
  return (
    <Found said={said} empty="이 말에 맞는 쇼호스트가 없어요.">
      {(broadcasts) =>
        [...new Set(broadcasts.map(({ hostId }) => hostId))].map((hostId) => {
          const theirs = broadcasts.filter((each) => each.hostId === hostId);
          return { title: theirs[0].hostNickname, broadcasts: theirs };
        })
      }
    </Found>
  );
}

type Section = { title?: string; broadcasts: FoundBroadcast[] };

function Found({
  said,
  empty,
  children,
}: {
  said: Said;
  empty: string;
  children: (broadcasts: FoundBroadcast[]) => Section[];
}) {
  const {
    data: found,
    error,
    refetch,
    dataUpdatedAt,
  } = useQuery(foundBroadcastsQuery(said));
  const isOnAir = useOnAir(dataUpdatedAt);
  if (!found) {
    return error ? (
      <Notice onRetry={refetch}>{error.message}</Notice>
    ) : (
      <Notice>찾는 중</Notice>
    );
  }
  const data = found.filter(
    ({ id, status }) => status !== "LIVE" || isOnAir(id),
  );
  if (data.length === 0) {
    return (
      <Notice action={<LinkButton to="/live">방송 중인 방송 보기</LinkButton>}>
        {empty}
      </Notice>
    );
  }
  return children(data)
    .filter(({ broadcasts }) => broadcasts.length > 0)
    .map(({ title, broadcasts }) => (
      <LiveRow key={broadcasts[0].id} title={title} broadcasts={broadcasts} />
    ));
}
