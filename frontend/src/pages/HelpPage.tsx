import type { ReactNode } from "react";
import { koreanDay } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { FOCUS, PageTitle } from "../ui/parts";
import { NOTICES, QUESTIONS } from "./helpText";

/** 고객센터(R-519의 일부). 로그인 없이 읽는다. 본문은 서버에 묻지 않고, 상단 바의 조회는 다른 화면처럼 간다. */
export function HelpPage() {
  return (
    <article className="mx-auto max-w-2xl text-body-15 break-keep wrap-anywhere">
      <PageTitle>고객센터</PageTitle>
      <div className="grid grid-cols-1 gap-8">
        <Section title="공지사항">
          {NOTICES.map(({ date, title, body }) => (
            <Fold
              key={title}
              title={
                <span className="grid min-w-0 gap-1">
                  <span className="font-bold">{title}</span>
                  <time
                    dateTime={date}
                    className="text-caption-13 text-gray-500"
                  >
                    {koreanDay(date)}
                  </time>
                </span>
              }
            >
              {body}
            </Fold>
          ))}
        </Section>
        <Section title="자주 묻는 것">
          {QUESTIONS.map(({ question, answer }) => (
            <Fold
              key={question}
              title={<span className="min-w-0 font-bold">{question}</span>}
            >
              {answer}
            </Fold>
          ))}
        </Section>
        <p className="text-gray-500">
          찾는 답이 없나요? 문의하기는 준비하고 있어요.
        </p>
      </div>
    </article>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h2 className="mb-2 text-heading-20 font-bold">{title}</h2>
      <div className="divide-y divide-gray-200 border-y border-gray-200">
        {children}
      </div>
    </section>
  );
}

/** 눌러서 펼치는 한 칸. 기본 세모는 지우고 화살표를 돌린다. */
function Fold({ title, children }: { title: ReactNode; children: ReactNode }) {
  return (
    <details className="group">
      <summary
        className={`flex min-h-11 cursor-pointer list-none items-center justify-between gap-3 py-3 [&::-webkit-details-marker]:hidden ${FOCUS}`}
      >
        {title}
        <NextIcon className="size-4 shrink-0 rotate-90 group-open:-rotate-90" />
      </summary>
      <div className="pb-4">{children}</div>
    </details>
  );
}
