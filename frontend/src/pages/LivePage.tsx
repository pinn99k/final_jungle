import { LiveCard } from "../broadcast/LiveCard";
import { useLiveBroadcasts } from "../broadcast/useLiveBroadcasts";
import { comma } from "../ui/format";
import { LinkButton, Notice, PageTitle } from "../ui/parts";
import { ToTop } from "../ui/ToTop";

export function LivePage() {
  const { data, error, refetch } = useLiveBroadcasts();

  return (
    <div>
      <PageTitle>
        지금 방송 중
        {data && (
          <span className="ml-2 text-signal tabular-nums">
            {comma(data.length)}
          </span>
        )}
      </PageTitle>
      {!data && !error && <Notice>방송 목록을 불러오고 있어요.</Notice>}
      {error && (
        <Notice onRetry={refetch}>
          {data
            ? "방송 목록을 새로 불러오지 못했어요."
            : "방송 목록을 불러오지 못했어요."}
        </Notice>
      )}
      {data?.length === 0 && !error && (
        <Notice action={<LinkButton to="/shop">상품 둘러보기</LinkButton>}>
          지금은 진행 중인 방송이 없어요.
        </Notice>
      )}
      {data && data.length > 0 && (
        <ul
          aria-label="방송 목록"
          className="grid grid-cols-2 gap-x-3 gap-y-7 sm:grid-cols-3 md:gap-x-5 md:gap-y-10 lg:grid-cols-4"
        >
          {data.map((broadcast) => (
            <li key={broadcast.id} className="min-w-0">
              <LiveCard broadcast={broadcast} />
            </li>
          ))}
        </ul>
      )}
      <ToTop />
    </div>
  );
}
