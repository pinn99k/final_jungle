import { useQuery } from "@tanstack/react-query";
import { myBroadcastsQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { HostControls } from "../studio/HostControls";
import { LinkButton, Notice, PageTitle, Todo } from "../ui/parts";

/** 진행하는 사람이 방송하면서 보는 화면. */
export function StudioBroadcastPage({ id }: { id: number }) {
  const member = useMember();
  const {
    data: broadcasts,
    error,
    refetch,
    isFetchedAfterMount,
  } = useQuery(myBroadcastsQuery);

  // 보관해 둔 목록은 방송을 켜거나 끝내기 전의 것일 수 있다. 그것으로 방송을 켜지 않게 새로 읽은 것만 쓴다.
  if (!isFetchedAfterMount) return <Notice>불러오는 중</Notice>;

  if (error?.code === "UNAUTHORIZED") {
    return (
      <>
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LinkButton to="/login">로그인</LinkButton>
      </>
    );
  }
  if (error?.code === "FORBIDDEN") {
    return <Notice>쇼호스트와 기업만 볼 수 있는 화면이에요.</Notice>;
  }
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  if (!broadcasts || member === undefined) return <Notice>불러오는 중</Notice>;
  if (member === null) {
    // 방송은 읽었으니 로그인은 되어 있다. 누구인지만 읽지 못했다.
    return (
      <Notice onRetry={() => location.reload()}>
        내 정보를 불러오지 못했어요.
      </Notice>
    );
  }
  const broadcast = broadcasts.find((each) => each.id === id);
  if (!broadcast) return <Notice>맡은 방송이 아니에요.</Notice>;
  if (broadcast.hostId !== member.id) {
    return <Notice>쇼호스트에게 맡긴 방송이라 쇼호스트만 켤 수 있어요.</Notice>;
  }
  return (
    <>
      <PageTitle>방송 진행: {broadcast.title}</PageTitle>
      <HostControls id={id} initialStatus={broadcast.status} />
      <Todo flow="플로우 7. 손동작으로 방송 진행하기">
        손동작으로 상품 넘기기와 채팅 접기
      </Todo>
    </>
  );
}
