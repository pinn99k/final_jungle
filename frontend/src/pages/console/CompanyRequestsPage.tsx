import { useState } from "react";
import { Link } from "react-router";
import { type BroadcastRequest, useRequests } from "../../api/requests";
import { sampleCompany } from "../../api/sampleUser";
import { Badge } from "../../components/Badge";
import { ConsolePage } from "../../components/ConsolePage";
import { FilterButtons } from "../../components/FilterButtons";
import { dateTime } from "../../components/dateTime";

const filters = [
  { value: "all", label: "전체" },
  { value: "recruiting", label: "모집 중" },
  { value: "confirmed", label: "확정" },
] as const;

type Filter = (typeof filters)[number]["value"];

export function CompanyRequestsPage() {
  const [filter, setFilter] = useState<Filter>("all");
  const { data = [] } = useRequests();
  const requests = data
    .filter(
      ({ company, confirmed }) =>
        company === sampleCompany &&
        (filter === "all" || Boolean(confirmed) === (filter === "confirmed")),
    )
    .toSorted((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt));
  return (
    <ConsolePage
      title="방송 의뢰"
      action={
        <Link
          to="/console/company/requests/new"
          className="flex min-h-11 items-center bg-brand-600 px-5 text-[15px] font-bold text-white"
        >
          의뢰 등록
        </Link>
      }
    >
      <FilterButtons
        label="의뢰 보기"
        options={filters}
        value={filter}
        onChange={setFilter}
      />
      {requests.length > 0 ? (
        <ul className="border-t border-gray-200">
          {requests.map((request) => (
            <RequestRow key={request.id} request={request} />
          ))}
        </ul>
      ) : (
        <p className="text-sm text-gray-500">
          {filter === "all"
            ? "아직 올린 의뢰가 없어요. 의뢰 등록을 눌러 시작해 보세요."
            : "여기에 해당하는 의뢰가 없어요."}
        </p>
      )}
    </ConsolePage>
  );
}

function RequestRow({ request }: { request: BroadcastRequest }) {
  const { id, title, startsAt, minutes, confirmed, applicants } = request;
  return (
    <li className="flex flex-col gap-3 border-b border-gray-200 py-5 lg:flex-row lg:items-center lg:justify-between">
      <div className="flex min-w-0 flex-col items-start gap-1">
        {confirmed ? <Badge>확정</Badge> : <Badge tone="muted">모집 중</Badge>}
        <h2 className="font-bold">{title}</h2>
        <p className="text-sm text-gray-500">
          {dateTime(startsAt)} · {minutes}분 ·{" "}
          {confirmed
            ? `쇼호스트 ${confirmed.host}`
            : `지원 ${applicants.length}명`}
        </p>
      </div>
      <Link
        to={`/console/company/requests/${id}`}
        className="flex min-h-11 items-center self-start border border-gray-900 px-5 text-sm font-bold lg:self-auto"
      >
        {confirmed ? "의뢰 보기" : "지원자 보기"}
      </Link>
    </li>
  );
}
