import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router";
import {
  appliedRecruitmentsQuery,
  myRecruitmentsQuery,
  openRecruitmentsQuery,
} from "../api/queries";
import type { Recruitment } from "../api/recruitments";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { ChoiceChips } from "../products/ChoiceChips";
import { AppliedBadge, RecruitmentBadge } from "../ui/Badges";
import { koreanDay, koreanTime, won } from "../ui/format";
import { MoreButton } from "../ui/MoreButton";
import { FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 기업은 자기가 올린 모집 글을, 쇼호스트는 모집 중인 글과 지원한 글을 보는 화면. */
export function RecruitmentsPage() {
  const member = useMember();
  return (
    <>
      <PageTitle
        action={
          member?.role === "COMPANY" && (
            <LinkButton to="/recruitments/new" tone="primary">
              모집 글 올리기
            </LinkButton>
          )
        }
      >
        모집 글
      </PageTitle>
      {member === undefined ? (
        <Notice>불러오는 중</Notice>
      ) : member === null ? (
        <div className="text-center">
          <Notice>로그인해야 볼 수 있어요.</Notice>
          <LoginLink />
        </div>
      ) : member.role === "COMPANY" ? (
        <Mine />
      ) : member.role === "SHOWHOST" ? (
        <ForShowhost />
      ) : (
        <Notice>쇼호스트와 기업만 볼 수 있는 화면이에요.</Notice>
      )}
    </>
  );
}

function Mine() {
  const { data, error, refetch } = useQuery(myRecruitmentsQuery);
  if (!data && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!data) return <Notice>불러오는 중</Notice>;
  if (data.length === 0) {
    return (
      <Notice>
        올린 모집 글이 없어요. 맡길 쇼호스트가 없으면 조건을 적어 올려 보세요.
      </Notice>
    );
  }
  return <List recruitments={data} />;
}

/** 고른 목록을 주소에 담아, 글을 보고 뒤로 와도 그대로 있다. */
function ForShowhost() {
  const [params] = useSearchParams();
  const isApplied = params.get("view") === "applied";
  return (
    <>
      <div className="mb-4">
        <ChoiceChips
          inPlace
          label="볼 모집 글"
          choices={[
            { name: "모집 중", to: "/recruitments", isCurrent: !isApplied },
            {
              name: "지원한 글",
              to: "/recruitments?view=applied",
              isCurrent: isApplied,
            },
          ]}
        />
      </div>
      {isApplied ? <Applied /> : <Open />}
    </>
  );
}

function Applied() {
  const { data, error, refetch } = useQuery(appliedRecruitmentsQuery);
  if (!data && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!data) return <Notice>불러오는 중</Notice>;
  if (data.length === 0) {
    return (
      <Notice>
        아직 지원한 글이 없어요. 모집 중인 글을 보고 지원해 보세요.
      </Notice>
    );
  }
  return <List recruitments={data} />;
}

function Open() {
  const list = useInfiniteQuery(openRecruitmentsQuery);
  const { data, error, refetch } = list;
  if (!data && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!data) return <Notice>불러오는 중</Notice>;
  const recruitments = data.pages.flatMap((page) => page.recruitments);
  if (recruitments.length === 0) {
    return <Notice>지금 모집 중인 글이 없어요.</Notice>;
  }
  return (
    <>
      <List recruitments={recruitments} />
      <MoreButton {...list} what="모집 글" />
    </>
  );
}

function List({ recruitments }: { recruitments: Recruitment[] }) {
  return (
    <ul className="divide-y divide-gray-200 border-y border-gray-200">
      {recruitments.map((recruitment) => (
        <li key={recruitment.id}>
          <Row recruitment={recruitment} />
        </li>
      ))}
    </ul>
  );
}

function Row({ recruitment }: { recruitment: Recruitment }) {
  const {
    id,
    companyNickname,
    broadcastOn,
    pay,
    applyUntil,
    open,
    application,
    products,
  } = recruitment;
  const [first, ...others] = products;
  return (
    <Link
      to={`/recruitments/${id}`}
      className={`flex items-center gap-4 py-4 hover:bg-gray-100 sm:px-2 ${FOCUS}`}
    >
      <img
        src={first.imageUrl}
        alt=""
        className="size-16 shrink-0 rounded-lg bg-gray-100 object-cover md:size-20"
      />
      <span className="min-w-0 flex-1 break-keep wrap-anywhere">
        <span className="flex flex-wrap items-center gap-2 text-caption-13 text-gray-500">
          <RecruitmentBadge open={open} />
          {application && <AppliedBadge />}
          {companyNickname}
        </span>
        <b className="mt-1 block text-title-16">
          {koreanDay(broadcastOn)} 방송
        </b>
        <span className="line-clamp-2 text-body-14">
          {first.name}
          {others.length > 0 && ` 외 ${others.length}개`}
        </span>
        <span className="mt-1 flex flex-wrap gap-x-3 text-body-14 tabular-nums">
          <b>{won(pay)}</b>
          {open && (
            <span className="text-gray-500">{koreanTime(applyUntil)} 마감</span>
          )}
        </span>
      </span>
    </Link>
  );
}
