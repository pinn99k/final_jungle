import { useState } from "react";
import { Link } from "react-router";
import type { EndedBroadcast, EndedBroadcasts } from "../api/admin";
import type { EndReason } from "../api/broadcasts";
import { LoginLink } from "../auth/LoginLink";
import { ReplayDeletion } from "../broadcast/ReplayDeletion";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";
import { toKoreanInput } from "../ui/format";
import { Button, FOCUS, Notice } from "../ui/parts";
import { Warnings } from "./Warnings";

const END_REASON: Record<EndReason, string> = {
  HOST: "진행자 종료",
  OPERATOR: "운영자 종료",
  TIME_LIMIT: "시간 만료",
};

export function Ended({ ended }: { ended: EndedBroadcasts }) {
  const [term, setTerm] = useState("");
  const [reason, setReason] = useState("");
  const [sort, setSort] = useState("latest");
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
  const needle = term.trim().toLowerCase();
  const matches = ended.filter(
    (item) =>
      (!reason || item.endReason === reason) &&
      (item.title.toLowerCase().includes(needle) ||
        String(item.id) === needle.replace(/^#/, "")),
  );
  // 서버가 최근 20건을 최신순으로 준다. 원본 캐시의 순서는 바꾸지 않는다.
  if (sort === "oldest") matches.reverse();
  const reset = () => {
    setTerm("");
    setReason("");
    setSort("latest");
  };
  return (
    <section aria-label="종료 기록">
      <div className="grid grid-cols-2 items-end gap-3 md:grid-cols-[minmax(0,1fr)_10rem_10rem_auto]">
        <div className="col-span-2 md:col-span-1">
          <Field label="방송 검색">
            <input
              className={INPUT}
              type="search"
              placeholder="방송 제목 또는 ID"
              value={term}
              onChange={(e) => setTerm(e.target.value)}
            />
          </Field>
        </div>
        <Field label="종료 사유">
          <select
            className={INPUT}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          >
            <option value="">전체 사유</option>
            {Object.entries(END_REASON).map(([id, label]) => (
              <option key={id} value={id}>
                {label}
              </option>
            ))}
          </select>
        </Field>
        <Field label="종료 시각">
          <select
            className={INPUT}
            value={sort}
            onChange={(e) => setSort(e.target.value)}
          >
            <option value="latest">최신순</option>
            <option value="oldest">오래된순</option>
          </select>
        </Field>
        <Button
          tone="plain"
          className="min-h-12! max-md:hidden!"
          onClick={reset}
        >
          초기화
        </Button>
      </div>
      <div className="mt-3 flex min-h-11 items-center justify-between gap-2 text-body-14">
        <p role="status" className="text-gray-500">
          최근 최대 20건 ·{" "}
          <b className="text-gray-900 tabular-nums">{matches.length}건 표시</b>
        </p>
        <button
          type="button"
          className={`min-h-11 min-w-11 font-bold hover:underline md:hidden ${FOCUS}`}
          onClick={reset}
        >
          초기화
        </button>
      </div>
      {matches.length === 0 ? (
        <Notice>조건에 맞는 방송이 없어요.</Notice>
      ) : (
        <table
          className="ended-table w-full table-fixed text-left text-body-14"
          aria-label="끝난 방송 목록"
        >
          <thead className="sticky top-16 z-10 bg-gray-100 text-caption-13 text-gray-500 max-lg:top-28 max-md:sr-only">
            <tr>
              <th scope="col">방송 제목 · ID</th>
              <th
                className="w-32"
                scope="col"
                aria-sort={sort === "latest" ? "descending" : "ascending"}
              >
                종료 시각 (KST)
              </th>
              <th className="w-28" scope="col">
                종료 사유
              </th>
              <th className="w-24" scope="col">
                리포트
              </th>
              <th className="w-36" scope="col">
                다시보기
              </th>
            </tr>
          </thead>
          <tbody>
            {matches.map((item) => (
              <EndedRow key={item.id} item={item} />
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

function EndedRow({ item }: { item: EndedBroadcast }) {
  const { id, title, endedAt, endReason, endNote, replay } = item;
  const [day, time] = toKoreanInput(new Date(endedAt)).split("T");
  return (
    <tr className="border-b border-gray-200 hover:bg-gray-50 focus-within:bg-gray-50">
      <th
        scope="row"
        className="min-w-0 font-normal wrap-anywhere max-md:col-span-2"
      >
        <div className="flex flex-wrap items-baseline gap-x-2">
          <b className="text-body-15 font-bold">{title}</b>
          <span className="text-caption-13 text-gray-500 tabular-nums">
            #{id}
          </span>
        </div>
        {endNote && (
          <p className="mt-1 text-body-14 text-gray-500">
            종료 메모 · {endNote}
          </p>
        )}
        <Warnings broadcastId={id} />
      </th>
      <td className="tabular-nums">
        <time dateTime={endedAt} className="flex gap-x-1 md:flex-col">
          <span>{day}</span>
          <span className="text-gray-500">{time}</span>
        </time>
      </td>
      <td className="max-md:text-right">
        <span
          className={`inline-flex min-h-6 items-center rounded px-2 text-caption-12 font-bold ${endReason === "OPERATOR" ? "bg-brand-50 text-brand-600" : "bg-gray-100 text-gray-900"}`}
        >
          {END_REASON[endReason]}
        </span>
      </td>
      <td>
        <Link
          target="_blank"
          rel="noopener"
          to={`/broadcasts/${id}/report`}
          aria-label={`${title} #${id} 리포트 (새 탭)`}
          className={`inline-flex min-h-11 min-w-11 items-center gap-1 font-bold text-brand-600 hover:underline ${FOCUS}`}
        >
          리포트 <span aria-hidden>↗</span>
        </Link>
      </td>
      <td className="max-md:text-right">
        {replay === "NONE" ? (
          <span className="text-gray-500">삭제 대상 아님</span>
        ) : (
          <ReplayDeletion id={id} title={title} replay={replay} />
        )}
      </td>
    </tr>
  );
}
