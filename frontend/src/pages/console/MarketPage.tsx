import { useState } from "react";
import { Link } from "react-router";
import {
  type BroadcastRequest,
  hasApplied,
  useRequests,
} from "../../api/requests";
import { sampleHost } from "../../api/sampleUser";
import { Badge } from "../../components/Badge";
import { ConsolePage } from "../../components/ConsolePage";
import { FilterButtons } from "../../components/FilterButtons";
import { dateTime } from "../../components/dateTime";

const filters = [
  { value: "all", label: "전체" },
  { value: "applied", label: "지원한 의뢰" },
] as const;

// 모집 중인 의뢰만 나온다. 확정된 방송은 '내 방송'에서 본다.
export function MarketPage() {
  const [filter, setFilter] = useState<"all" | "applied">("all");
  const { data = [] } = useRequests();
  const requests = data.filter(
    (request) =>
      !request.confirmed &&
      (filter === "all" || hasApplied(request, sampleHost)),
  );
  return (
    <ConsolePage title="의뢰 마켓">
      <FilterButtons
        label="의뢰 보기"
        options={filters}
        value={filter}
        onChange={setFilter}
      />
      {requests.length > 0 ? (
        <ul className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {requests.map((request) => (
            <RequestCard key={request.id} request={request} />
          ))}
        </ul>
      ) : (
        <p className="text-sm text-gray-500">
          {filter === "all"
            ? "지금 모집 중인 의뢰가 없어요."
            : "아직 지원한 의뢰가 없어요."}
        </p>
      )}
    </ConsolePage>
  );
}

function RequestCard({ request }: { request: BroadcastRequest }) {
  return (
    <li>
      <Link
        to={`/console/host/requests/${request.id}`}
        className="flex h-full flex-col gap-3 border border-gray-200 p-5"
      >
        <p className="flex flex-wrap items-center gap-2 text-[13px] text-gray-500">
          {hasApplied(request, sampleHost) ? (
            <Badge tone="muted">지원함</Badge>
          ) : (
            <Badge>모집 중</Badge>
          )}
          {dateTime(request.deadline)} 마감
        </p>
        <h2 className="font-bold">{request.title}</h2>
        <p className="text-sm text-gray-500">
          {request.company} · {dateTime(request.startsAt)} · {request.minutes}분
        </p>
        <p className="flex flex-wrap gap-x-4 text-sm">
          <b>보수 {request.pay}</b>
          <span className="text-gray-500">
            상품 {request.products.length}개
          </span>
          <span className="text-gray-500">
            지원 {request.applicants.length}명
          </span>
        </p>
      </Link>
    </li>
  );
}
