import { useState, type ReactNode } from "react";
import { Link, useSearchParams } from "react-router";
import { useQuery } from "@tanstack/react-query";
import { inquiryQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { LoginLink } from "../auth/LoginLink";
import { Caption, InquiryList, Response } from "../inquiry/InquiryList";
import { useNotificationSession } from "../notification/useNotificationSession";
import { FOCUS, Notice, LinkButton, PageTitle } from "../ui/parts";

function Frame({
  seller = false,
  children,
  live = false,
}: {
  live?: boolean;
  seller?: boolean;
  children: ReactNode;
}) {
  const member = useMember();
  const session = useNotificationSession();
  return (
    <div className="mx-auto max-w-3xl">
      <PageTitle>
        {live ? "라이브 Q&A" : seller ? "상품 문의함" : "내 상품 문의"}
      </PageTitle>
      {session.lost ? (
        <Notice onRetry={() => location.reload()}>
          로그인 정보가 바뀌었어요.
        </Notice>
      ) : member === undefined ? (
        <Notice>불러오는 중</Notice>
      ) : !member ? (
        <Notice action={<LoginLink />}>로그인하면 문의를 볼 수 있어요.</Notice>
      ) : member.role !== (seller ? "COMPANY" : "BUYER") ? (
        <Notice>이 계정으로 볼 수 없는 화면이에요.</Notice>
      ) : (
        children
      )}
    </div>
  );
}

export function InquiriesPage() {
  return (
    <Frame>
      <InquiryList scope="mine" />
    </Frame>
  );
}

export function InquiryPage({ id }: { id: number }) {
  return (
    <Frame>
      <Single id={id} />
    </Frame>
  );
}

function Single({ id }: { id: number }) {
  const member = useMember()!;
  const session = useNotificationSession();
  const { data, error, refetch } = useQuery(
    inquiryQuery(id, member.id, session.token),
  );
  return (
    <>
      {data ? (
        <>
          <Caption row={data} />
          <h2 className="my-5 text-heading-20 font-bold whitespace-pre-wrap wrap-anywhere">
            {data.question}
          </h2>
          <Response row={data} />
        </>
      ) : error ? (
        <Notice onRetry={refetch}>{error.message}</Notice>
      ) : (
        <Notice>불러오는 중</Notice>
      )}
      <LinkButton to="/inquiries" className="mt-5">
        내 문의 목록
      </LinkButton>
    </>
  );
}

export function SellerInquiriesPage() {
  const [params] = useSearchParams();
  const id = Number(params.get("broadcastId"));
  const broadcastId = Number.isSafeInteger(id) && id > 0 ? id : undefined;
  const [answered, toggle] = useState(false);
  return (
    <Frame seller live={!!broadcastId}>
      <div className="group/inbox">
        <div
          className={`mb-5 flex flex-wrap items-center justify-between gap-x-4 border-b border-gray-200 ${answered ? "group-has-[details[open]_form]/inbox:hidden" : "group-has-[form]/inbox:hidden"}`}
        >
          <div className="flex gap-5">
            {[false, true].map((v) => (
              <button
                type="button"
                key={String(v)}
                className={`min-h-12 border-b-2 px-1 text-body-15 font-bold ${v === answered ? "border-gray-900 text-gray-900" : "border-transparent text-gray-500 hover:text-gray-900"} ${FOCUS}`}
                aria-pressed={v === answered}
                onClick={() => toggle(v)}
              >
                {v ? "답변 완료" : "답변 대기"}
              </button>
            ))}
          </div>
          {broadcastId && (
            <Link
              to="/seller/inquiries"
              className={`inline-flex min-h-11 items-center text-body-14 font-bold text-brand-600 hover:underline ${FOCUS}`}
            >
              모든 상품 문의 보기
            </Link>
          )}
        </div>
        <InquiryList
          key={String(broadcastId) + "-" + String(answered)}
          broadcastId={broadcastId}
          scope={answered ? "answered" : "waiting"}
        />
      </div>
    </Frame>
  );
}
