import { useEffect, useState, type RefObject } from "react";
import type { PageInfo } from "../api/admin";
import type { PageTrail } from "./usePageTrail";
import { NextIcon } from "./icons";
import { FOCUS } from "./parts";

function pages({ totalCount, pageSize }: PageInfo) {
  return Math.ceil(totalCount / pageSize);
}

export function PageRange({ info }: { info?: PageInfo }) {
  if (!info) return null;
  const { page, pageSize, totalCount } = info;
  if (!totalCount) return <strong className="text-gray-900">전체 0건</strong>;
  const format = (n: number) => n.toLocaleString("ko-KR");
  const first = (page - 1) * pageSize + 1;
  const last = Math.min(page * pageSize, totalCount);
  return (
    <span className="inline-flex flex-wrap items-center gap-x-2 gap-y-1 tabular-nums">
      <strong className="text-gray-900">
        전체 {format(totalCount)}건
        {totalCount > 1 &&
          (first === last
            ? ` 중 ${format(first)}번째`
            : ` 중 ${format(first)}–${format(last)}건`)}
      </strong>
      <span>
        {format(page)} / {format(pages(info))}페이지
      </span>
      {page === pages(info) && pages(info) > 1 && (
        <span className="font-bold text-brand-600">마지막 페이지</span>
      )}
    </span>
  );
}

type Props = {
  label: string;
  trail: PageTrail;
  info?: PageInfo;
  start: RefObject<HTMLElement | null>;
  onMove?: () => void;
};

export function Pagination({ label, trail, info, start, onMove }: Props) {
  const page = info?.page ?? trail.page;
  const last = info ? pages(info) : 0;
  // 조치 후 마지막 페이지가 사라지면 서버가 돌려준 위치에서 계속한다.
  useEffect(() => {
    if (page !== trail.page) trail.move(page);
  }, [page, trail]);
  if (page === 1 && last <= 1) return null;

  function go(target: number) {
    if (target === page || target < 1 || target > Math.max(last, page)) return;
    onMove?.();
    trail.move(target);
    start.current?.focus({ preventScroll: true });
    start.current?.scrollIntoView({ block: "start" });
  }

  const first = Math.max(1, Math.min(page - 2, last - 4));
  const button = `inline-flex min-h-11 min-w-11 items-center justify-center rounded-xl text-body-14 font-bold tabular-nums hover:bg-gray-100 disabled:cursor-not-allowed disabled:text-gray-500 disabled:hover:bg-white aria-[current=page]:bg-action aria-[current=page]:text-action-ink ${FOCUS}`;
  return (
    <nav
      aria-label={label + " 페이지"}
      className="sticky bottom-0 z-10 flex flex-wrap items-center justify-center gap-y-1 border-t border-gray-200 bg-white py-2 sm:gap-x-1"
    >
      <button
        type="button"
        className={button}
        disabled={page === 1}
        onClick={() => go(1)}
      >
        처음
      </button>
      <button
        type="button"
        className={button}
        disabled={page === 1}
        aria-label="이전"
        onClick={() => go(page - 1)}
      >
        <NextIcon className="size-4 rotate-180" />
        <span className="max-md:sr-only">이전</span>
      </button>
      <div className="hidden items-center gap-1 md:flex">
        {Array.from({ length: Math.min(last, 5) }, (_, i) => first + i).map(
          (n) => (
            <button
              key={n}
              type="button"
              className={button}
              aria-label={n + "페이지"}
              aria-current={page === n ? "page" : undefined}
              onClick={() => go(n)}
            >
              {n}
            </button>
          ),
        )}
      </div>
      {last > 1 ? (
        <Jump key={page + "-" + last} page={page} last={last} go={go} />
      ) : (
        <span className="px-2 text-body-14">{page}페이지</span>
      )}
      <button
        type="button"
        className={button}
        disabled={page >= last}
        aria-label="다음"
        onClick={() => go(page + 1)}
      >
        <span className="max-md:sr-only">다음</span>
        <NextIcon className="size-4" />
      </button>
      <button
        type="button"
        className={button}
        disabled={page >= last}
        onClick={() => go(last)}
      >
        마지막
      </button>
    </nav>
  );
}

function Jump({
  page,
  last,
  go,
}: {
  page: number;
  last: number;
  go: (n: number) => void;
}) {
  const [input, setInput] = useState(String(page));
  const [invalid, setInvalid] = useState(false);
  return (
    <form
      className="flex items-center gap-1 text-body-14 tabular-nums md:order-last md:ml-4 md:border-l md:border-gray-200 md:pl-4"
      onSubmit={(e) => {
        e.preventDefault();
        const value = Number(input);
        if (!/^\d+$/.test(input) || value < 1 || value > last) {
          setInvalid(true);
          return;
        }
        setInput(String(value));
        go(value);
      }}
    >
      <input
        aria-label="이동할 페이지"
        aria-invalid={invalid}
        inputMode="numeric"
        maxLength={10}
        value={input}
        onFocus={(e) => e.target.select()}
        onChange={(e) => {
          setInput(e.target.value);
          setInvalid(false);
        }}
        className={`min-h-11 w-12 rounded-xl border border-gray-300 text-center text-base font-bold aria-invalid:border-danger ${FOCUS}`}
      />
      <span className="text-gray-500">/ {last}</span>
      <button
        type="submit"
        className={`min-h-11 min-w-11 rounded-xl bg-gray-100 font-bold hover:bg-gray-200 ${FOCUS}`}
      >
        이동
      </button>
      {invalid && (
        <span
          role="alert"
          className="absolute right-0 bottom-full rounded-xl border border-gray-200 bg-white px-3 py-2 font-semibold text-danger"
        >
          1부터 {last}까지 숫자를 입력해 주세요.
        </span>
      )}
    </form>
  );
}
