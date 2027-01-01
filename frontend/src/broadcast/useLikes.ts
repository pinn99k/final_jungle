import { tapFeedback } from "../ui/feedback";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { cancelLike, like, type Likes } from "../api/likes";
import { likesQuery } from "../api/queries";
import { type Live, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";

/** 좋아요의 수와 누르기. 그리는 일은 LikeButton이 한다. */
export function useLikes(broadcastId: number, live: Live) {
  const client = useQueryClient();
  const query = likesQuery(broadcastId);
  const { data, error, refetch } = useQuery(query);
  useReadAgain(live, query.queryKey);

  // 소식은 지금의 수만 담고 온다. 누가 눌렀는지는 없어서 '내가 눌렀는가'는 읽은 값을 그대로 쓴다.
  const [news, setNews] = useState<{ count: number; at: number }>();
  useNews<{ count: number }>(live, "LIKES_CHANGED", ({ count }) =>
    setNews({ count, at: Date.now() }),
  );
  const likes: Likes | undefined =
    news && data && news.at >= data.askedAt
      ? { ...data, count: news.count }
      : data;

  const press = useMutation({
    mutationKey: query.queryKey,
    mutationFn: ({ mine }: Likes) =>
      mine ? like(broadcastId) : cancelLike(broadcastId),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    // 내 화면은 서버의 답을 기다리지 않고 먼저 바꾼다. 맞는 수는 1초 안에 소식으로 온다.
    onMutate: async (next) => {
      await client.cancelQueries(query);
      const before = client.getQueryData(query.queryKey);
      client.setQueryData(query.queryKey, { ...next, askedAt: Date.now() });
      return before;
    },
    onSuccess: (_, { mine }) => {
      if (mine) tapFeedback();
      // 답을 기다리는 사이에 연결이 이어지면 그때 읽은 값이 누르기 전의 것일 수 있다. 소식에는 '내가 눌렀는가'가 없어 여기서 맞춘다.
      client.setQueryData(query.queryKey, (now) => now && { ...now, mine });
      if (client.isFetching(query)) void client.invalidateQueries(query);
    },
    onError: (_, __, before) => {
      client.setQueryData(query.queryKey, before);
      // 답만 못 받고 서버에서는 됐을 수도 있다.
      void client.invalidateQueries(query);
    },
  });

  return {
    likes,
    error: likes ? undefined : error,
    reload: refetch,
    /** 누른 대로 되지 않은 까닭. */
    failure:
      press.error && likes?.mine !== press.variables.mine
        ? press.error
        : undefined,
    toggle: () => {
      // press.isPending은 다시 그려야 바뀐다. 그 전에 한 번 더 누른 것도 막는다.
      if (!likes || client.isMutating({ mutationKey: query.queryKey })) return;
      press.mutate({
        mine: !likes.mine,
        count: Math.max(0, likes.count + (likes.mine ? -1 : 1)),
      });
    },
  };
}
