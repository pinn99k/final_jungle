import { useQuery } from "@tanstack/react-query";
import { Fragment, useState } from "react";
import { usePageTrail } from "../ui/usePageTrail";
import { Link, useSearchParams } from "react-router";
import type { Member } from "../api/auth";
import { endedBroadcastsQuery, warningRecordsQuery } from "../api/queries";
import { UserMenu } from "../app/UserMenu";
import { ProductReviews } from "../admin/ProductReviews";
import { Ended } from "../admin/Ended";
import { initialFilters } from "../api/admin";
import { LiveMonitor } from "../admin/LiveMonitor";
import { SpeechControl } from "../admin/SpeechControl";
import { WarningContext, groupWarnings } from "../admin/warningRecords";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { toKoreanInput } from "../ui/format";
import {
  AiIcon,
  AllIcon,
  RefreshIcon,
  ProductsIcon,
  SpeakerIcon,
  StudioIcon,
} from "../ui/icons";
import { Button, FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";
import { SoonNote } from "../ui/Soon";
import { Wordmark } from "../ui/Wordmark";
import { TimelineAdmin } from "./TimelineAdmin";
import "../admin/console.css";

/** 가려 둔 동안에는 묻지 않고, 다시 보는 순간 바로 읽는다. */
const KEEP_FRESH = {
  refetchInterval: 10_000,
  refetchOnWindowFocus: true,
  refetchOnReconnect: true,
};

/** 운영자가 방송을 끝내고, 끝난 방송과 이유, 걸린 말을 보는 화면. */
export function AdminPage() {
  const member = useMember();
  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (!member)
    return (
      <Notice action={<LoginLink />}>운영자 계정으로 로그인해 주세요.</Notice>
    );
  if (member.role !== "ADMIN")
    return (
      <Notice action={<LinkButton to="/">첫 화면으로</LinkButton>}>
        운영자만 볼 수 있는 화면이에요.
      </Notice>
    );

  return <Console member={member} key={member.id} />;
}

const tasks = [
  { id: "live", label: "방송 중", icon: StudioIcon },
  { id: "ended", label: "끝난 방송", icon: AllIcon },
  { id: "products", label: "상품 검수", icon: ProductsIcon },
  { id: "speech", label: "STT 설정", icon: SpeakerIcon },
  { id: "timeline", label: "AI 타임라인", icon: AiIcon },
];

function Console({ member }: { member: Member }) {
  const [params] = useSearchParams();
  const task = tasks.find((item) => item.id === params.get("view")) ?? tasks[0];
  const view = task.id;
  const live = useLiveBroadcasts();
  const { lost } = useNotificationSession();
  const [filters, setFilters] = useState(initialFilters);
  const trail = usePageTrail(JSON.stringify(filters));
  const history = useQuery({
    ...endedBroadcastsQuery(filters, trail.page),
    ...KEEP_FRESH,
    enabled: view === "ended" && !lost,
  });
  const listing = view === "live" || (view === "ended" && !lost);
  const warnings = useQuery({
    ...warningRecordsQuery,
    ...KEEP_FRESH,
    enabled: view === "live",
  });
  const groups = groupWarnings(
    view === "ended" ? history.data?.warnings : warnings.data,
  );
  const current = view === "live" ? live : history;
  const refreshing =
    current.isRefetching || (view === "live" && warnings.isRefetching);
  return (
    <div className="min-h-dvh bg-white text-gray-900">
      <header className="sticky top-0 z-30 flex h-16 items-center gap-3 border-b border-gray-200 bg-white px-4 lg:px-6">
        <Link to="/" className={`inline-flex min-h-11 items-center ${FOCUS}`}>
          <Wordmark />
        </Link>
        <span className="border-l border-gray-300 pl-3 text-title-16 font-extrabold">
          운영 콘솔
        </span>
        <Link
          to="/"
          className={`ml-auto inline-flex min-h-11 items-center text-body-14 font-bold hover:underline max-sm:hidden ${FOCUS}`}
        >
          쇼핑 홈으로
        </Link>
        <div className="flex items-center gap-1 max-sm:ml-auto">
          <span className="max-w-40 truncate text-body-14 font-semibold max-md:hidden">
            {member.nickname}
          </span>
          <UserMenu member={member} />
        </div>
      </header>
      <div className="grid min-h-[calc(100dvh-4rem)] grid-rows-[auto_1fr] lg:grid-cols-[13rem_minmax(0,1fr)] lg:grid-rows-1 xl:grid-cols-[15rem_minmax(0,1fr)]">
        <aside className="sticky top-16 z-20 bg-gray-900 lg:static">
          <nav
            aria-label="운영 업무"
            className="console-nav lg:sticky lg:top-16"
          >
            {tasks.map(({ id, label, icon: Icon }) => (
              <Fragment key={id}>
                {(id === "live" || id === "speech") && (
                  <span className="console-group max-lg:hidden">
                    {id === "live" ? "운영 관리" : "방송 설정"}
                  </span>
                )}
                <Link
                  to={id === "live" ? "/admin" : "/admin?view=" + id}
                  aria-current={id === view ? "page" : undefined}
                  className={FOCUS}
                >
                  <Icon className="size-5 max-lg:hidden" />
                  {label}
                  {id === "live" && live.data && (
                    <span
                      aria-hidden
                      className="ml-auto text-caption-13 tabular-nums max-lg:hidden"
                    >
                      {live.data.length}
                    </span>
                  )}
                </Link>
              </Fragment>
            ))}
            <Link to="/studio/trial" className={FOCUS}>
              <AiIcon className="size-5 max-lg:hidden" />
              시험 시나리오
            </Link>
          </nav>
        </aside>
        <main className="min-w-0 px-4 pt-5 pb-12 sm:px-6 lg:px-8 lg:pt-8 xl:px-10">
          <PageTitle
            action={
              listing && (
                <div className="flex items-center gap-3">
                  {current.data && (
                    <span
                      role="status"
                      className={`flex items-center gap-1.5 text-caption-13 font-semibold ${current.error ? "text-warning" : "text-gray-500"}`}
                    >
                      <span
                        className={`size-2 rounded-full ${current.error ? "bg-warning" : "bg-leaf"}`}
                      />
                      {current.error ? "갱신 지연" : "자동 갱신"}
                      <span className="tabular-nums max-sm:hidden">
                        ·{" "}
                        {toKoreanInput(new Date(current.dataUpdatedAt)).slice(
                          11,
                        )}{" "}
                        기준
                      </span>
                    </span>
                  )}
                  <Button
                    tone="plain"
                    className="min-w-11 gap-1.5 px-3! text-body-14!"
                    aria-busy={refreshing}
                    onClick={() => {
                      void current.refetch({ cancelRefetch: false });
                      if (view === "live")
                        void warnings.refetch({ cancelRefetch: false });
                    }}
                  >
                    <RefreshIcon
                      className={
                        refreshing
                          ? "size-4 motion-safe:animate-spin"
                          : "size-4"
                      }
                    />
                    <span className="max-sm:sr-only">새로고침</span>
                  </Button>
                </div>
              )
            }
          >
            {view === "speech" ? "음성 인식(STT) 설정" : task.label}
            {view === "live" && live.data && (
              <span
                aria-live="polite"
                className="ml-2 text-signal tabular-nums"
              >
                {live.data.length}
                <span className="sr-only">개 방송 중</span>
              </span>
            )}
          </PageTitle>
          {view === "live" &&
            (warnings.error || typeof warnings.data === "string") && (
              <p role="status" className="mb-3 text-body-14 text-warning">
                {groups
                  ? "걸린 말 갱신이 지연돼 이전 기록을 표시해요."
                  : "걸린 말 기록을 확인할 수 없어요. 새로고침해 주세요."}
              </p>
            )}
          <WarningContext value={groups}>
            {/* 업무를 오가거나 목록이 갱신돼도 적던 종료 사유와 검색 조건을 유지한다. */}
            <div hidden={view !== "live"}>
              <LiveMonitor query={live} />
            </div>
            <div hidden={view !== "ended"}>
              {lost && view === "ended" && (
                <Notice onRetry={() => location.reload()}>
                  로그인 정보가 바뀌었어요. 새로고침해 주세요.
                </Notice>
              )}
              {!lost && (
                <Ended
                  history={history}
                  trail={trail}
                  filters={filters}
                  setFilters={setFilters}
                />
              )}
              <SoonNote className="mt-4 inline-block" feature="R-503">
                사건 확인 준비 중
              </SoonNote>
            </div>
          </WarningContext>
          {view === "speech" && <SpeechControl />}
          {view === "timeline" && <TimelineAdmin />}
          <ProductReviews active={view === "products"} />
        </main>
      </div>
    </div>
  );
}
