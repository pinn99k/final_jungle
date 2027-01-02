import type { ReactNode } from "react";
import { useSearchParams } from "react-router";
import { useQuery } from "@tanstack/react-query";
import { inquiryQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { LoginLink } from "../auth/LoginLink";
import { Caption, InquiryList, Response } from "../inquiry/InquiryList";
import { useNotificationSession } from "../notification/useNotificationSession";
import { SellerInbox } from "../inquiry/SellerInbox";
import { Notice, LinkButton, PageTitle } from "../ui/parts";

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
  return (
    <Frame seller live={!!broadcastId}>
      <SellerInbox broadcastId={broadcastId} />
    </Frame>
  );
}
