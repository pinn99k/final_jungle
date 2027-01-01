import { useState, type ReactNode } from "react";
import { NextIcon } from "../ui/icons";
import { FOCUS, PageTitle } from "../ui/parts";
import { goToGroup, type sectionsReady } from "./listingRules";

export function ListingGuide({ appeal = false }: { appeal?: boolean }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <PageTitle
        action={
          <button
            type="button"
            className={
              "inline-flex min-h-11 items-center gap-1 text-body-14 font-bold " +
              FOCUS
            }
            aria-controls="listing-guide"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
          >
            판매 기준 {open ? "접기" : "보기"}
            <NextIcon
              className={open ? "size-4 -rotate-90" : "size-4 rotate-90"}
            />
          </button>
        }
      >
        {appeal ? "상품 반려 이의제기" : "상품 올리기"}
      </PageTitle>
      <div
        hidden={!open}
        id="listing-guide"
        className="mb-6 rounded-xl bg-gray-50 px-5 py-4"
      >
        <dl className="grid gap-x-6 gap-y-3 text-body-14 break-keep md:grid-cols-[auto_1fr]">
          <dt className="font-bold">판매할 수 있어요</dt>
          <dd>
            의류, 생활용품, 식품 등 실제로 배송할 상품을 등록해 주세요. 대표
            사진에는 판매할 상품 전체가 보여야 해요.
          </dd>
          <dt className="font-bold">운영자가 확인해요</dt>
          <dd>
            중고·리퍼 상품, 건강기능식품, 의료기기, 주류와 목록에 없는 종류는
            판매 조건을 확인한 뒤 공개 여부를 결정해요.
          </dd>
          <dt className="font-bold">판매할 수 없어요</dt>
          <dd>
            살아있는 동물, 담배, 의약품, 무기·폭발물, 위조품, 계정과 개인정보는
            판매할 수 없어요. 외부 결제 유도도 금지돼요.
          </dd>
        </dl>
      </div>
    </>
  );
}

export function ListingChecklist({
  sections,
  children,
}: {
  sections: ReturnType<typeof sectionsReady>;
  children: ReactNode;
}) {
  const completed = sections.filter((s) => s.done).length;
  const next = sections.find((s) => !s.done);
  const count = (
    <span className="font-bold tabular-nums">
      {completed} / {sections.length}
    </span>
  );
  return (
    <div className="product-submit">
      <nav aria-label="필수 정보 작성 현황" className="listing-steps">
        <h2 className="flex items-center justify-between text-title-16 font-bold">
          필수 정보
          <span className="text-brand-600">{count}</span>
        </h2>
        {sections.map(({ id, label, done }) => (
          <button
            key={id}
            type="button"
            onClick={() => goToGroup(id)}
            className={
              "flex min-h-11 w-full items-center gap-3 rounded-lg text-left text-body-15 hover:bg-gray-50 " +
              FOCUS
            }
          >
            <span
              className={
                done
                  ? "grid size-5 place-items-center rounded-full bg-brand-600 text-white"
                  : "size-5 rounded-full border border-gray-300"
              }
            >
              {done && (
                <svg viewBox="0 0 16 16" className="size-4" aria-hidden="true">
                  <path
                    d="M3.5 8l3 3L13 4.5"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  />
                </svg>
              )}
            </span>
            {label}
            <span className="sr-only">
              {done ? " 입력 완료" : " 입력 필요"}
            </span>
            <NextIcon className="ml-auto size-4 text-gray-500" />
          </button>
        ))}
      </nav>
      <div className="listing-mobile-progress">
        {next ? (
          <button
            type="button"
            onClick={() => goToGroup(next.id)}
            className={
              "flex min-h-11 flex-col items-start justify-center text-caption-13 " +
              FOCUS
            }
          >
            <span className="text-gray-500">필수 정보 {count}</span>
            <span className="inline-flex items-center gap-1 text-body-14 font-bold">
              {next.label}
              <NextIcon className="size-4" />
            </span>
          </button>
        ) : (
          <span className="text-body-14 font-bold text-brand-600">
            필수 정보 {count}
          </span>
        )}
      </div>
      {children}
    </div>
  );
}
