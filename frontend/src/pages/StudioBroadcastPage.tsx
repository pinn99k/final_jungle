import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Navigate } from "react-router";
import { PresenterPage } from "./PresenterPage";
import { EndButton } from "../studio/EndButton";
import {
  endBroadcast,
  type Broadcast,
  type MyBroadcast,
} from "../api/broadcasts";
import { broadcastQuery, myBroadcastsQuery } from "../api/queries";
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
  // 두 종류 모두 aiHosted다. 내 방송 목록과 같이 맡긴 방송은 전용 화면으로 보낸다.
  if (broadcast.ai && broadcast.status !== "ENDED")
    return <Navigate replace to={`/studio/ai/${id}`} />;
  // 직접 진행하는 방송은 종류를 확인하기 전에 실제 기기를 열면 안 된다.
  if (!monitoring && member.role === "COMPANY" && broadcast.status !== "ENDED")
    return <OwnBroadcast broadcast={broadcast} />;
  return (
    <HostControls
      id={id}
      title={broadcast.title}
      initialStatus={broadcast.status}
      monitoring={monitoring}
    />
  );
}

function OwnBroadcast({ broadcast }: { broadcast: MyBroadcast }) {
  const [openedAt] = useState(Date.now);
  const detail = useQuery(broadcastQuery(broadcast.id));
  if (!detail.isFetchedAfterMount) return <Notice>불러오는 중</Notice>;
  const data = detail.data;
  if (
    (detail.error && detail.dataUpdatedAt < openedAt) ||
    !data ||
    data.id !== broadcast.id ||
    typeof data.aiHosted !== "boolean"
  )
    return (
      <Notice onRetry={detail.refetch}>방송 종류를 확인하지 못했어요.</Notice>
    );
  if (data.aiHosted) return <ReopenPresenter broadcast={data} />;
  return (
    <HostControls
      id={broadcast.id}
      title={broadcast.title}
      initialStatus={broadcast.status}
      monitoring={false}
    />
  );
}

function ReopenPresenter({ broadcast }: { broadcast: Broadcast }) {
  // 이 창에서 방송을 켠 뒤 상세가 갱신돼도 송출 중인 진행 화면을 유지한다.
  const [initial] = useState(broadcast);
  const queries = useQueryClient();
  const end = useMutation({
    mutationFn: () => endBroadcast(initial.id),
    onSettled: () => {
      void queries.invalidateQueries(broadcastQuery(initial.id));
      void queries.invalidateQueries(myBroadcastsQuery);
    },
  });
  if (initial.status === "SCHEDULED" && broadcast.status !== "ENDED") {
    if (initial.products.length !== 1)
      return (
        <Notice>상품 하나를 등록한 AI 방송만 다시 준비할 수 있어요.</Notice>
      );
    return (
      <div className="shop-page mx-auto pb-16">
        <PresenterPage id={initial.products[0].id} reservation={initial.id} />
      </div>
    );
  }
  if (end.isSuccess || broadcast.status === "ENDED")
    return (
      <Notice action={<LinkButton to="/studio">내 방송으로</LinkButton>}>
        방송이 끝났어요.
      </Notice>
    );
  return (
    <Notice
      action={
        <EndButton
          id={initial.id}
          startedAt={initial.startedAt}
          busy={end.isPending}
          onEnd={() => end.mutate()}
        />
      }
    >
      {end.error
        ? end.error.message
        : "AI 방송 중이에요. 이 창에서는 방송을 끝낼 수 있어요."}
    </Notice>
  );
}
