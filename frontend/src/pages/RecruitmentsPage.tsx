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
import { ListFilter } from "../ui/ListFilter";
import { NextIcon } from "../ui/icons";
import { MoreButton } from "../ui/MoreButton";
import { FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

/** 기업은 자기가 올린 모집 글을, 쇼호스트는 모집 중인 글과 지원한 글을 보는 화면. */
export function RecruitmentsPage() {
  const member = useMember();
  return (
    <div className="desk-page">
      <PageTitle
        action={
          member?.role === "COMPANY" ? (
            <div className="flex flex-wrap gap-2">
              <LinkButton to="/recruitments/showhosts">
                쇼호스트 찾기
              </LinkButton>
              <LinkButton to="/recruitments/new" tone="primary">
                모집 글 올리기
              </LinkButton>
            </div>
          ) : (
            member?.role === "SHOWHOST" && (
              <LinkButton to="/recruitments/profile">내 소개 관리</LinkButton>
            )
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
    </div>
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
  return (
    <ListFilter
      items={data}
      label="모집 상태"
      filters={[
        { key: "open", name: "모집 중", accepts: (post) => post.open },
        { key: "closed", name: "마감", accepts: (post) => !post.open },
      ]}
    >
      {(visible) => <List recruitments={visible} />}
    </ListFilter>
  );
}

/** 고른 목록을 주소에 담아, 글을 보고 뒤로 와도 그대로 있다. */
function ForShowhost() {
  const [params] = useSearchParams();
  const isApplied = params.get("view") === "applied";
  return (
    <>
      <div className="post-filter">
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
    <ul className="work-list invitation-list">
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
    <Link to={`/recruitments/${id}`} className={`invitation-row ${FOCUS}`}>
      <span className="work-thumbnail">
        {first && <img loading="lazy" src={first.imageUrl} alt="" />}
      </span>
      <span className="invitation-title">
        <span className="flex flex-wrap items-center gap-2 text-caption-13 text-gray-500">
          <RecruitmentBadge open={open} />
          {application && <AppliedBadge />}
          {companyNickname}
        </span>
        <b>{koreanDay(broadcastOn)} 방송</b>
        <span className="line-clamp-2 text-body-14 text-gray-500">
          {first?.name ?? "현재 공개 중인 상품이 없어요"}
          {others.length > 0 && ` 외 ${others.length}개`}
        </span>
      </span>
      <span className="invitation-pay">
        <b>{won(pay)}</b>
        {open && <span>{koreanTime(applyUntil)} 마감</span>}
      </span>
      <NextIcon className="size-4 text-gray-500" />
    </Link>
  );
}
