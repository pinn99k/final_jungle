import { type ReactNode } from "react";
import { Link, useSearchParams } from "react-router";
import { useQuery } from "@tanstack/react-query";
import { showhostQuery, showhostsQuery } from "../api/queries";
import type { HostSummary } from "../api/showhosts";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { comma, won } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { INPUT } from "../ui/input";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

const listPath = "/recruitments/showhosts";

function ForCompany({ children }: { children: (id: number) => ReactNode }) {
  const member = useMember();
  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (!member)
    return <Notice action={<LoginLink />}>로그인해야 볼 수 있어요.</Notice>;
  if (member.role !== "COMPANY")
    return <Notice>기업 회원만 쇼호스트를 찾을 수 있어요.</Notice>;
  return children(member.id);
}

export function ShowhostSearchPage() {
  return (
    <div className="desk-page">
      <PageTitle action={<LinkButton to="/recruitments">모집 글</LinkButton>}>
        쇼호스트 찾기
      </PageTitle>
      <ForCompany>{(id) => <Search company={id} />}</ForCompany>
    </div>
  );
}

function Search({ company }: { company: number }) {
  const [params, setParams] = useSearchParams();
  const name = params.get("name") ?? "";
  const { data, error, refetch } = useQuery(showhostsQuery(company, name));
  return (
    <>
      <form
        role="search"
        aria-label="쇼호스트"
        className="flex items-end gap-2"
        key={name}
        onSubmit={(e) => {
          e.preventDefault();
          const text = String(
            new FormData(e.currentTarget).get("name") ?? "",
          ).trim();
          if (text === name) void refetch();
          else setParams(text ? { name: text } : {});
        }}
      >
        <input
          name="name"
          aria-label="쇼호스트 닉네임"
          type="search"
          defaultValue={name}
          className={INPUT + " max-w-lg"}
          placeholder="닉네임으로 찾기"
        />
        <Button type="submit" className="min-h-12 shrink-0">
          검색
        </Button>
      </form>
      <p className="mt-6 mb-3 text-body-14 break-keep text-gray-500">
        우리 회사가 맡긴 전체 종료 방송 기준 · 회당 판매액 높은 순
      </p>
      {error ? (
        <Notice onRetry={refetch}>{error.message}</Notice>
      ) : !data ? (
        <Notice>쇼호스트를 찾는 중</Notice>
      ) : !data.length ? (
        <Notice
          action={
            name ? <LinkButton to={listPath}>전체 보기</LinkButton> : undefined
          }
        >
          {name
            ? "검색 결과가 없어요. 닉네임을 확인해 주세요."
            : "아직 등록된 쇼호스트가 없어요."}
        </Notice>
      ) : (
        <ul
          aria-label="쇼호스트 검색 결과"
          className="divide-y divide-gray-200 border-y border-gray-200"
        >
          {data.map((host) => (
            <li key={host.id}>
              <Link
                to={listPath + "/" + host.id + queryFor(name)}
                className={
                  "grid items-center gap-x-4 gap-y-3 py-5 hover:bg-gray-50 max-md:grid-cols-[1fr_auto] md:grid-cols-[minmax(0,1fr)_minmax(0,2fr)_auto] md:px-3 " +
                  FOCUS
                }
              >
                <span className="text-title-16 font-bold wrap-anywhere">
                  {host.nickname}
                </span>
                <div className="max-md:col-span-2 max-md:row-start-2">
                  <Performance host={host} />
                </div>
                <span className="flex min-h-11 items-center gap-1 text-body-14 font-bold text-brand-600">
                  소개 보기
                  <NextIcon />
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}

function queryFor(name: string) {
  return name ? "?name=" + encodeURIComponent(name) : "";
}

function Performance({ host: h }: { host: HostSummary }) {
  if (!h.broadcastCount)
    return (
      <span className="text-body-14 text-gray-500">자사 방송 이력 없음</span>
    );
  return (
    <dl className="grid grid-cols-[1fr_1.3fr_1.4fr] gap-2 text-body-14 break-keep wrap-anywhere tabular-nums">
      <div>
        <dt className="text-gray-500">종료 방송</dt>
        <dd className="mt-1 font-bold">{comma(h.broadcastCount)}회</dd>
      </div>
      <div>
        <dt className="text-gray-500">평균 입장자</dt>
        <dd className="mt-1 font-bold">
          {h.averageVisitors === null
            ? "기록 없음"
            : comma(h.averageVisitors) + "명"}
        </dd>
        {h.recordedCount > 0 && h.recordedCount < h.broadcastCount && (
          <dd className="text-caption-12 text-gray-500">
            {comma(h.recordedCount)}회 기준
          </dd>
        )}
      </div>
      <div>
        <dt className="text-gray-500">회당 판매액</dt>
        <dd className="mt-1 font-bold">
          {h.averageSales === null ? "기록 없음" : won(h.averageSales)}
        </dd>
      </div>
    </dl>
  );
}

export function ShowhostDetailPage({ id }: { id: number }) {
  const [params] = useSearchParams();
  return (
    <div className="desk-page">
      <PageTitle
        action={
          <LinkButton to={listPath + queryFor(params.get("name") ?? "")}>
            검색 목록
          </LinkButton>
        }
      >
        쇼호스트 소개
      </PageTitle>
      <ForCompany>
        {(company) => <Detail company={company} id={id} />}
      </ForCompany>
    </div>
  );
}

function Detail({ company, id }: { company: number; id: number }) {
  const { data: host, error, refetch } = useQuery(showhostQuery(company, id));
  if (error)
    return error.status === 404 ? (
      <Notice>찾을 수 없는 쇼호스트예요.</Notice>
    ) : (
      <Notice onRetry={refetch}>{error.message}</Notice>
    );
  if (!host) return <Notice>소개를 불러오는 중</Notice>;
  return (
    <article className="max-w-3xl divide-y divide-gray-200">
      <header className="flex flex-wrap items-center justify-between gap-3 pb-5">
        <h2 className="text-heading-24 font-extrabold wrap-anywhere">
          {host.nickname}
        </h2>
        {host.hasPublicProfile && (
          <LinkButton to={"/profiles/" + host.id}>공개 프로필 보기</LinkButton>
        )}
      </header>
      <section className="space-y-4 py-6">
        <h3 className="text-title-16 font-bold">쇼호스트가 직접 작성한 경력</h3>
        <p className="text-body-15 whitespace-pre-wrap wrap-anywhere">
          {host.career ?? "아직 등록한 경력이 없어요."}
        </p>
        {host.videoUrl ? (
          <a
            href={host.videoUrl}
            target="_blank"
            rel="noopener noreferrer"
            className={
              "inline-flex min-h-11 items-center text-body-15 font-bold text-brand-600 underline underline-offset-4 " +
              FOCUS
            }
          >
            유튜브에서 대표 영상 보기 (새 탭)
          </a>
        ) : (
          <p className="text-body-14 text-gray-500">
            등록된 대표 영상이 없어요.
          </p>
        )}
      </section>
      <section className="space-y-4 py-6">
        <h3 className="text-title-16 font-bold">살구가 집계한 자사 실적</h3>
        <p className="text-body-14 break-keep text-gray-500">
          우리 회사가 맡긴 전체 종료 방송 기준이에요. 평균 입장자는 기록이 있는
          방송만 계산해요.
        </p>
        <Performance host={host} />
      </section>
    </article>
  );
}
