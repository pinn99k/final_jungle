import { useState } from "react";
import { Link } from "react-router";
import { type Broadcast, useBroadcasts } from "../../api/broadcasts";
import {
  type BroadcastRequest,
  useCancelConfirmed,
  useRequests,
} from "../../api/requests";
import { sampleHost } from "../../api/sampleUser";
import { Badge } from "../../components/Badge";
import { ConfirmDialog } from "../../components/ConfirmDialog";
import { ConsolePage } from "../../components/ConsolePage";
import { FilterButtons } from "../../components/FilterButtons";
import { LiveBadge } from "../../components/LiveBadge";
import { dateTime } from "../../components/dateTime";

const filters = [
  { value: "upcoming", label: "방송 중 · 예정" },
  { value: "ended", label: "지난 방송" },
] as const;

export function HostBroadcastsPage() {
  const [filter, setFilter] = useState<"upcoming" | "ended">("upcoming");
  const { data = [] } = useBroadcasts();
  const { data: requests = [] } = useRequests();
  const broadcasts = data
    .filter(
      ({ host, status }) =>
        host === sampleHost && (status === "ENDED") === (filter === "ended"),
    )
    .toSorted((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt));
  return (
    <ConsolePage title="내 방송">
      <FilterButtons
        label="방송 보기"
        options={filters}
        value={filter}
        onChange={setFilter}
      />
      {broadcasts.length > 0 ? (
        <ul className="border-t border-gray-200">
          {broadcasts.map((broadcast) => (
            <BroadcastRow
              key={broadcast.id}
              broadcast={broadcast}
              request={requests.find(
                ({ confirmed }) => confirmed?.broadcastId === broadcast.id,
              )}
            />
          ))}
        </ul>
      ) : (
        <p className="text-sm text-gray-500">
          {filter === "ended"
            ? "아직 끝난 방송이 없어요."
            : "확정된 방송이 없어요. 의뢰 마켓에서 지원해 보세요."}
        </p>
      )}
    </ConsolePage>
  );
}

type RowProps = {
  broadcast: Broadcast;
  /** 이 방송을 만든 의뢰 */
  request?: BroadcastRequest;
};

function BroadcastRow({ broadcast, request }: RowProps) {
  const { mutate: cancel, error } = useCancelConfirmed();
  const { id, title, company, startsAt, status } = broadcast;
  return (
    <li className="flex flex-col gap-4 border-b border-gray-200 py-5 lg:flex-row lg:items-center lg:justify-between">
      <div className="flex min-w-0 flex-col items-start gap-1">
        {status === "LIVE" && <LiveBadge />}
        {status === "SCHEDULED" && <Badge>확정</Badge>}
        {status === "ENDED" && <Badge tone="muted">종료</Badge>}
        <h2 className="font-bold">{title}</h2>
        <p className="text-sm text-gray-500">
          {company} · {dateTime(startsAt)}
        </p>
        {error && (
          <p role="alert" className="text-sm text-danger">
            {error.message}
          </p>
        )}
      </div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
        {request && (
          <Link
            to={`/console/host/requests/${request.id}`}
            className="flex min-h-11 items-center underline"
          >
            의뢰 내용
          </Link>
        )}
        {request && status === "SCHEDULED" && (
          <ConfirmDialog
            trigger={
              <button type="button" className="min-h-11 px-2 underline">
                방송 취소
              </button>
            }
            title="이 방송을 취소할까요?"
            description="취소하면 이 의뢰는 다시 모집 중이 되고, 기업이 다른 쇼호스트를 골라요."
            confirmLabel="방송 취소"
            onConfirm={() => cancel(request)}
          />
        )}
        {status !== "ENDED" && (
          <Link
            to={`/studio/${id}`}
            className="flex min-h-11 items-center border border-gray-900 px-5 font-bold"
          >
            스튜디오 열기
          </Link>
        )}
      </div>
    </li>
  );
}
