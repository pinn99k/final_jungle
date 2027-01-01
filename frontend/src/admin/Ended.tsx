import type { UseQueryResult } from "@tanstack/react-query";
import type { PageTrail } from "../ui/usePageTrail";
import {
  useEffect,
  useRef,
  useState,
  type Dispatch,
  type SetStateAction,
} from "react";
import { Link } from "react-router";
import {
  initialFilters,
  type EndedBroadcast,
  type EndedFilters,
  type EndedPage,
} from "../api/admin";
import type { EndReason } from "../api/broadcasts";
import { ReplayDeletion } from "../broadcast/ReplayDeletion";
import { toKoreanInput } from "../ui/format";
import { PlayIcon, SearchIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { Pagination } from "../ui/Pagination";
import { FOCUS, Notice } from "../ui/parts";
import { ReplayVisibilityButton } from "./ReplayVisibilityButton";
import { Warnings } from "./Warnings";

const END_REASON: Record<EndReason, string> = {
  HOST: "진행자 종료",
  OPERATOR: "운영자 종료",
  TIME_LIMIT: "시간 만료",
};

const scopes = [
  ["", "전체"],
  ["PUBLIC", "공개"],
  ["PRIVATE", "비공개"],
] as const;

type Props = {
  history: UseQueryResult<EndedPage>;
  trail: PageTrail;
  filters: EndedFilters;
  setFilters: Dispatch<SetStateAction<EndedFilters>>;
};

export function Ended({ history, filters, setFilters, trail }: Props) {
  const start = useRef<HTMLDivElement>(null);
  const [term, setTerm] = useState("");
  const [notice, setNotice] = useState("");
  const { data, error } = history;
  // 한글이 조합되는 도중에는 검색 요청을 모아서 보낸다.
  useEffect(() => {
    if (term.trim() === filters.q) return;
    const timer = setTimeout(
      () => setFilters((old) => ({ ...old, q: term.trim() })),
      250,
    );
    return () => clearTimeout(timer);
  }, [term, filters.q, setFilters]);
  useEffect(() => {
    if (!notice) return;
    const timer = setTimeout(() => setNotice(""), 4000);
    return () => clearTimeout(timer);
  }, [notice]);

  const recordingEnabled = data?.recordingEnabled;
  // 저장은 끝났지만 다시 읽지 못한 동안에도 현재 필터를 지킨다.
  const rows = data?.broadcasts.filter(
    (row) =>
      !filters.visibility ||
      (row.replay === "DELETABLE" &&
        row.replayHidden === (filters.visibility === "PRIVATE")),
  );
  const matches = !!(filters.q || filters.reason || filters.visibility);
  const reset = () => {
    setTerm("");
    setFilters(initialFilters);
    trail.reset();
  };
  return (
    <section aria-label="종료 기록" className="ended-history">
      <div className="flex items-center justify-between gap-2 border-b border-gray-200">
        <div
          role="group"
          aria-label="다시보기 공개 상태"
          className="flex gap-5 sm:gap-7"
        >
          {scopes.map(([value, label]) => (
            <button
              key={value}
              type="button"
              aria-pressed={filters.visibility === value}
              className={`min-h-12 min-w-11 border-b-3 border-transparent text-body-15 font-bold text-gray-500 hover:text-gray-900 aria-pressed:border-apricot aria-pressed:text-gray-900 ${FOCUS}`}
              onClick={() => setFilters({ ...filters, visibility: value })}
            >
              {label}
            </button>
          ))}
        </div>
        <span className="text-caption-13 text-gray-500 max-sm:hidden">
          다시보기는 정상 종료 후 최대 7일간 제공돼요.
        </span>
      </div>
      <div className="my-4 grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] items-center gap-2 md:my-5 md:grid-cols-[minmax(0,1fr)_10rem_9rem_auto]">
        <label className="relative min-w-0 max-md:col-span-3">
          <SearchIcon className="pointer-events-none absolute top-3.5 left-4 size-5 text-gray-500" />
          <input
            className={`${INPUT} mt-0! pl-11!`}
            type="search"
            aria-label="방송 검색"
            placeholder="방송 제목 또는 ID 검색"
            maxLength={200}
            value={term}
            onChange={(event) => setTerm(event.target.value)}
          />
        </label>
        <select
          className={`${INPUT} mt-0! px-2! md:px-4!`}
          aria-label="종료 사유"
          value={filters.reason}
          onChange={(event) =>
            setFilters({
              ...filters,
              reason: event.target.value as EndedFilters["reason"],
            })
          }
        >
          <option value="">전체 사유</option>
          {Object.entries(END_REASON).map(([id, label]) => (
            <option key={id} value={id}>
              {label}
            </option>
          ))}
        </select>
        <select
          className={`${INPUT} mt-0! px-2! md:px-4!`}
          aria-label="종료 시각"
          value={filters.oldest ? "oldest" : "latest"}
          onChange={(event) =>
            setFilters({ ...filters, oldest: event.target.value === "oldest" })
          }
        >
          <option value="latest">최신순</option>
          <option value="oldest">오래된순</option>
        </select>
        <button
          type="button"
          onClick={reset}
          className={`min-h-11 min-w-11 px-1 text-body-14 font-bold hover:underline md:px-3 ${FOCUS}`}
        >
          초기화
        </button>
      </div>
      <div
        ref={start}
        tabIndex={-1}
        role="status"
        className="mb-3 flex min-h-8 scroll-mt-32 flex-wrap items-center justify-between gap-2 text-body-14 text-gray-500 tabular-nums outline-none lg:scroll-mt-20"
      >
        <span>
          <strong className="text-gray-900">{trail.index + 1}페이지</strong>
          {rows && <> · {rows.length}건 표시</>}
        </span>
        <span>
          {matches ? "검색 조건 적용 중 · " : ""}
          {filters.oldest ? "오래된 종료 순" : "최근 종료 순"}
        </span>
      </div>
      {recordingEnabled === false && (
        <p
          role="status"
          className="mb-4 text-body-14 font-semibold break-keep text-warning"
        >
          서버 녹화가 꺼져 있어 다시보기를 재생할 수 없어요. 공개 상태는 변경할
          수 있어요.
        </p>
      )}
      {notice && (
        <p
          role="status"
          className="fixed bottom-6 left-1/2 z-40 w-max max-w-[calc(100%-2rem)] -translate-x-1/2 rounded-xl bg-gray-900 px-5 py-3 text-body-14 font-semibold break-keep text-white shadow-float"
        >
          {notice}
        </p>
      )}
      {!rows ? (
        error ? (
          <Notice onRetry={history.refetch}>{error.message}</Notice>
        ) : (
          <Notice>끝난 방송을 불러오는 중이에요.</Notice>
        )
      ) : rows.length === 0 ? (
        <Notice>
          {trail.index > 0
            ? "이 페이지에 남은 방송이 없어요. 이전 페이지를 확인해 주세요."
            : matches
              ? "조건에 맞는 방송이 없어요."
              : "끝난 방송이 없어요."}
        </Notice>
      ) : (
        <>
          <table
            className="ended-table w-full table-fixed text-left text-body-14"
            aria-label="끝난 방송 목록"
          >
            <thead className="sticky top-16 z-10 bg-gray-100 text-caption-13 text-gray-500 max-lg:top-28">
              <tr>
                <th scope="col">방송 제목</th>
                <th
                  scope="col"
                  className="w-39 xl:w-46"
                  aria-sort={filters.oldest ? "ascending" : "descending"}
                >
                  종료 정보 (KST)
                </th>
                <th scope="col" className="w-26">
                  공개 상태
                </th>
                <th scope="col" className="w-56 xl:w-62">
                  다시보기 관리
                </th>
                <th scope="col" className="w-19 text-center">
                  리포트
                </th>
                <th scope="col" className="w-15 text-center">
                  <span className="sr-only">다시보기 삭제</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((item) => (
                <EndedRow
                  key={item.id}
                  item={item}
                  recordingEnabled={!!recordingEnabled}
                  onSaved={setNotice}
                />
              ))}
            </tbody>
          </table>
        </>
      )}
      <Pagination
        label="끝난 방송"
        trail={trail}
        next={data?.nextBefore}
        start={start}
      />
    </section>
  );
}

function EndedRow({
  item,
  recordingEnabled,
  onSaved,
}: {
  item: EndedBroadcast;
  recordingEnabled: boolean;
  onSaved: (message: string) => void;
}) {
  const { id, title, endedAt, endReason, endNote, replay, replayHidden } = item;
  const manageable = replay === "DELETABLE";
  return (
    <tr className="border-b border-gray-200 hover:bg-gray-50 focus-within:bg-gray-50">
      <th scope="row" className="min-w-0 font-normal wrap-anywhere">
        <b className="text-body-15 font-bold">{title}</b>
        <span className="mt-1 block text-caption-13 text-gray-500 tabular-nums">
          #{id}
        </span>
        {endNote && (
          <p className="mt-1 text-body-14 text-gray-500">
            종료 메모 · {endNote}
          </p>
        )}
        <Warnings broadcastId={id} />
      </th>
      <td className="ended-time text-caption-13 text-gray-500">
        <time
          dateTime={endedAt}
          className="text-body-14 whitespace-nowrap text-gray-900 tabular-nums"
        >
          {toKoreanInput(new Date(endedAt)).replace("T", " ")}
        </time>
        <span
          className={endReason === "OPERATOR" ? "font-bold text-danger" : ""}
        >
          {END_REASON[endReason]}
        </span>
      </td>
      <td className="ended-status">
        {manageable ? (
          <span
            className={`inline-flex min-h-7 items-center gap-1.5 rounded-md px-2 text-caption-13 font-bold ${replayHidden ? "bg-gray-100 text-gray-900" : "bg-leaf/10 text-gray-900"}`}
          >
            {replayHidden ? (
              <svg
                aria-hidden="true"
                viewBox="0 0 20 20"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.7"
                className="size-3.5"
              >
                <rect x="4" y="8" width="12" height="10" rx="2" />
                <path d="M6.5 8V5.5a3.5 3.5 0 0 1 7 0V8" />
              </svg>
            ) : (
              <span className="size-1.5 rounded-full bg-leaf" />
            )}
            {replayHidden ? "비공개" : "공개"}
          </span>
        ) : (
          <span className="text-caption-13 whitespace-nowrap text-gray-500">
            {replay === "DELETED" ? "다시보기 삭제됨" : "다시보기 없음"}
          </span>
        )}
      </td>
      <td className="ended-actions">
        {manageable && (
          <div className="flex items-center gap-2 max-md:[&>*:not(dialog)]:grow">
            {recordingEnabled && (
              <Link
                to={`/broadcasts/${id}`}
                target="_blank"
                rel="noopener"
                aria-label={`${title} #${id} 다시보기 (새 탭)`}
                className={`inline-flex min-h-11 min-w-24 items-center justify-center gap-1.5 rounded-xl bg-brand-50 px-3 font-bold whitespace-nowrap text-brand-600 motion-safe:transition-colors hover:bg-brand-100 ${FOCUS}`}
              >
                <PlayIcon className="size-4" />
                다시보기
              </Link>
            )}
            <ReplayVisibilityButton
              key={String(replayHidden)}
              item={item}
              onSaved={onSaved}
            />
          </div>
        )}
      </td>
      <td className="ended-report">
        <Link
          target="_blank"
          rel="noopener"
          to={`/broadcasts/${id}/report`}
          aria-label={`${title} #${id} 리포트 (새 탭)`}
          className={`inline-flex min-h-11 min-w-11 items-center gap-1 font-semibold whitespace-nowrap text-gray-900 hover:underline ${FOCUS}`}
        >
          리포트 <span aria-hidden>↗</span>
        </Link>
      </td>
      <td className="ended-delete">
        {manageable && (
          <ReplayDeletion id={id} title={title} replay={replay} compact />
        )}
      </td>
    </tr>
  );
}
