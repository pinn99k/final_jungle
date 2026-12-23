import { useState } from "react";
import { type BroadcastRequest, useRequests } from "../../api/requests";
import { sampleCompany } from "../../api/sampleUser";
import { Badge } from "../../components/Badge";
import { LinkButton } from "../../components/Button";
import { ConsolePage } from "../../components/ConsolePage";
import { FilterButtons } from "../../components/FilterButtons";
import { byStartsAt, dateTime } from "../../components/dateTime";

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
    .toSorted(byStartsAt);
  return (
    <ConsolePage
      title="방송 의뢰"
      action={
        <LinkButton to="/console/company/requests/new">의뢰 등록</LinkButton>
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
      <LinkButton
        to={`/console/company/requests/${id}`}
        variant="secondary"
        className="self-start lg:self-auto"
      >
        {confirmed ? "의뢰 보기" : "지원자 보기"}
      </LinkButton>
    </li>
  );
}
