import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { myBroadcastsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { HostControls } from "../studio/HostControls";
import { LinkButton, Notice } from "../ui/parts";

/** 진행자와 방송을 맡긴 기업이 함께 보는 화면. */
export function StudioBroadcastPage({ id }: { id: number }) {
  const member = useMember();
  const [openedAt] = useState(Date.now);
  const {
    data: broadcasts,
    error,
    refetch,
    dataUpdatedAt,
    isFetchedAfterMount,
  } = useQuery(myBroadcastsQuery);

  // 보관해 둔 목록은 방송을 켜거나 끝내기 전의 것일 수 있다. 그것으로 방송을 켜지 않게 새로 읽은 것만 쓴다.
  if (!isFetchedAfterMount) return <Notice>불러오는 중</Notice>;

  // 한 번 새로 읽었으면 다시 읽다 실패해도 화면을 내리지 않는다. 내리면 방송 중인 카메라가 꺼진다.
  const failure = dataUpdatedAt < openedAt ? error : null;
  if (failure?.code === "UNAUTHORIZED") {
    return (
      <div className="text-center">
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LoginLink />
      </div>
    );
  }
  if (failure?.code === "FORBIDDEN") {
    return <Notice>쇼호스트와 기업만 볼 수 있는 화면이에요.</Notice>;
  }
  if (failure) return <Notice onRetry={refetch}>{failure.message}</Notice>;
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
  if (!broadcast) {
    return (
      <Notice action={<LinkButton to="/studio">내 방송으로</LinkButton>}>
        맡은 방송이 아니에요.
      </Notice>
    );
  }
  const monitoring = broadcast.hostId !== member.id;
  if (monitoring && member.role !== "COMPANY") {
    return <Notice>맡은 방송이 아니에요.</Notice>;
  }
  return (
    <HostControls
      id={id}
      title={broadcast.title}
      initialStatus={broadcast.status}
      monitoring={monitoring}
    />
  );
}
