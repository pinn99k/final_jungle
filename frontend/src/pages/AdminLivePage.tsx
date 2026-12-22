import { TriangleAlert } from "lucide-react";
import { Link } from "react-router";
import { isSample } from "../api/isSample";
import {
  type MonitoredBroadcast,
  useMonitoredBroadcasts,
} from "../api/monitor";
import { dateTime } from "../components/dateTime";

export function AdminLivePage() {
  const broadcasts = useMonitoredBroadcasts();
  const warned = broadcasts.filter((item) => item.latestWarning).length;
  return (
    <section className="flex h-full flex-col gap-6 overflow-y-auto p-4 lg:p-8">
      <header className="flex flex-col gap-1">
        <h1 className="text-2xl font-bold">실시간 관제</h1>
        {broadcasts.length > 0 && (
          <p className="text-sm text-dark-muted">
            방송 중 {broadcasts.length}개 · 경고가 있는 방송{" "}
            <span className={warned > 0 ? "font-bold text-dark-danger" : ""}>
              {warned}개
            </span>
          </p>
        )}
      </header>
      {broadcasts.length > 0 ? (
        <table className="w-full text-left text-sm">
          <thead className="border-y border-dark-line text-[13px] text-dark-muted">
            <tr>
              <th className="p-3 font-normal">방송</th>
              <th className="hidden p-3 font-normal lg:table-cell">
                기업 · 쇼호스트
              </th>
              <th className="p-3 font-normal">최근 경고</th>
            </tr>
          </thead>
          <tbody>
            {broadcasts.map((broadcast) => (
              <Row key={broadcast.id} broadcast={broadcast} />
            ))}
          </tbody>
        </table>
      ) : (
        <p className="text-sm text-dark-muted">
          {isSample
            ? "지금 방송 중인 방송이 없어요."
            : "방송 관제는 준비 중이에요."}
        </p>
      )}
    </section>
  );
}

// 좁은 화면에서는 가운데 칸을 숨기고 같은 내용을 방송 제목 아래에 둔다.
function Row({ broadcast }: { broadcast: MonitoredBroadcast }) {
  const { latestWarning } = broadcast;
  const people = `${broadcast.company} · ${broadcast.host}`;
  return (
    <tr
      className={`border-b border-dark-line align-top lg:align-middle ${latestWarning ? "bg-dark-danger-soft" : ""}`}
    >
      <td className="w-1/2 px-3 py-1">
        <Link
          to={`/live/${broadcast.id}`}
          className="flex min-h-11 items-center font-bold"
        >
          {broadcast.title}
        </Link>
        <p className="pb-2 text-[13px] text-dark-muted lg:hidden">{people}</p>
      </td>
      <td className="hidden px-3 lg:table-cell">{people}</td>
      <td className="px-3 py-3">
        {latestWarning ? (
          <div className="flex gap-2">
            <TriangleAlert
              size={18}
              strokeWidth={1.5}
              aria-hidden
              className="shrink-0 text-dark-danger"
            />
            <div className="flex flex-col gap-1">
              <p className="font-bold text-dark-danger">
                {latestWarning.reason}
              </p>
              <p>“{latestWarning.quote}”</p>
              <p className="text-[13px] text-dark-muted tabular-nums">
                {dateTime(latestWarning.at)}
              </p>
            </div>
          </div>
        ) : (
          <span className="text-dark-muted">없음</span>
        )}
      </td>
    </tr>
  );
}
