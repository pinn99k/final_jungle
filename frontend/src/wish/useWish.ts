import {
  type QueryClient,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { tokenOf } from "../api/auth";
import type { ApiError } from "../api/client";
import {
  loseSession,
  notificationSessionQuery,
  WISH_IDS_KEY,
  WISHES_KEY,
  wishesQuery,
  wishIdsQuery,
  type WishNotice,
  wishNoticeQuery,
} from "../api/queries";
import {
  addWish,
  removeWish,
  type WishIds,
  type WishList,
} from "../api/wishes";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";

/** 찜 등록과 해제는 누른 순서대로 하나씩 보낸다. 겹치면 먼저 누른 결과가 나중 상태를 덮을 수 있다. */
export const WISH_WORK = {
  mutationKey: ["wish"],
  scope: { id: "wish" },
  networkMode: "always",
} as const;

export const setWishNotice = (
  client: QueryClient,
  notice: WishNotice | null,
) => {
  client.setQueryData(wishNoticeQuery.queryKey, notice);
};

/** 카드마다 BroadcastChannel·storage 리스너를 늘리지 않도록 세션 상태만 읽는다. 구독은 WishBar·useWishes·UserMenu가 맡는다. */
function useSessionState() {
  return useQuery(notificationSessionQuery).data;
}

/** 내가 찜한 상품 번호 집합. 비로그인이나 비소비자, 세션이 끝난 상태에서는 비어 있다. */
export function useWishIds() {
  const member = useMember();
  const { token, lost } = useSessionState();
  const isBuyer = member?.role === "BUYER";
  const { data } = useQuery({
    ...wishIdsQuery(member?.id ?? 0, token),
    enabled: isBuyer && !lost,
  });
  const ids =
    isBuyer && !lost && data ? new Set<number>(data.productIds) : undefined;
  return {
    ids,
    lost,
    isWished: (productId: number, fallback = false) =>
      ids ? ids.has(productId) : isBuyer && !lost && fallback,
  };
}

/** 찜한 상품 목록. 다른 탭에서 계정이 바뀌거나 로그인이 풀리면 lost에 까닭이 남고 목록을 숨긴다. */
export function useWishes(buyerId: number) {
  const { token, lost } = useNotificationSession();
  const { data, error, refetch } = useQuery({
    ...wishesQuery(buyerId, token),
    enabled: !lost,
  });
  return { wishes: lost ? undefined : data, error, refetch, lost };
}

type ToggleInput = {
  productId: number;
  wish: boolean;
  /** 같은 useMutation에서 연달아 호출해도 콜백이 덮어쓰이지 않도록 요청 변수에 실어 보낸다. */
  onSucceeded?: () => void;
};

function updateIds(
  current: number[],
  productId: number,
  wish: boolean,
): WishIds {
  const rest = current.filter((id) => id !== productId);
  return { productIds: wish ? [productId, ...rest] : rest };
}

export function useToggleWish() {
  const client = useQueryClient();
  const member = useMember();
  const { token } = useSessionState();

  return useMutation<void, ApiError, ToggleInput, { hadId: boolean }>({
    ...WISH_WORK,
    mutationFn: async ({ productId, wish }) => {
      const csrf = await tokenOf(
        member === undefined ? undefined : (member?.id ?? null),
      );
      if (wish) {
        await addWish(productId, csrf);
      } else {
        await removeWish(productId, csrf);
      }
    },
    onMutate: ({ productId, wish }) => {
      setWishNotice(client, null);
      // cancelQueries는 호출 즉시 AbortSignal을 중단한다. await로 미루지 않아 연타 시 클릭 간 캐시 경합이 생기지 않는다.
      void client.cancelQueries({ queryKey: WISH_IDS_KEY });
      const key =
        member?.role === "BUYER"
          ? wishIdsQuery(member.id, token).queryKey
          : null;
      const existing = key ? client.getQueryData<WishIds>(key) : undefined;
      // /wishes에서 ID 목록보다 목록 응답이 먼저 도착했을 때도 토글이 자연스럽게 반영되게 한다.
      const fallbackIds =
        !existing && member?.role === "BUYER"
          ? (client
              .getQueryData<WishList>(wishesQuery(member.id, token).queryKey)
              ?.items.map((item) => item.productId) ?? [])
          : [];
      const current = existing?.productIds ?? fallbackIds;
      const hadId = current.includes(productId);
      if (key) {
        client.setQueryData<WishIds>(key, updateIds(current, productId, wish));
      }
      return { hadId };
    },
    onSuccess: async (_data, { productId, wish, onSucceeded }) => {
      onSucceeded?.();
      const session = client.getQueryData(notificationSessionQuery.queryKey);
      if (!wish) {
        // 해제에 성공한 상품은 이후 다시 찜해도 새 가격이 기준이므로 이전 인하 문구를 지운다.
        client.setQueriesData<WishList>(
          { queryKey: WISHES_KEY },
          (list) =>
            list && {
              items: list.items.map((item) =>
                item.productId === productId
                  ? { ...item, wishedPrice: item.currentPrice, priceDrop: 0 }
                  : item,
              ),
            },
        );
      } else if (!session?.lost && member?.role === "BUYER") {
        // 캐시가 비어 있는 첫 목록 조회가 진행 중이면 invalidateQueries가 그 요청을 재사용하므로 먼저 취소한 뒤 새로 읽는다.
        await client.cancelQueries({ queryKey: WISHES_KEY });
        void client.invalidateQueries({ queryKey: WISHES_KEY });
      }
      // 연속 클릭 중 앞선 요청이 실패했더라도 마지막 요청이 성공하면 오류 띠를 지운다.
      if (client.isMutating(WISH_WORK) <= 1) {
        setWishNotice(client, null);
      }
    },
    onError: (error, { productId }, context) => {
      if (error.code === "UNAUTHORIZED" || error.code === "FORBIDDEN") {
        loseSession(client, error.code);
      } else if (
        context &&
        member?.role === "BUYER" &&
        client.isMutating(WISH_WORK) <= 1
      ) {
        // 뒤에 대기 중인 토글이 있으면 그 낙관적 상태를 덮어쓰지 않고 최종 동기화에 맡긴다.
        const key = wishIdsQuery(member.id, token).queryKey;
        client.setQueryData<WishIds>(key, (data) =>
          updateIds(data?.productIds ?? [], productId, context.hadId),
        );
      }
      setWishNotice(
        client,
        error.code === "UNAUTHORIZED"
          ? { kind: "login" }
          : { kind: "error", error },
      );
    },
    onSettled: () => {
      // 초기 조회 중 취소된 기존 ID나 연타 중 부분 실패가 있어도 마지막 요청 뒤 서버 ID 목록과 맞춘다.
      const session = client.getQueryData(notificationSessionQuery.queryKey);
      if (
        client.isMutating(WISH_WORK) <= 1 &&
        !session?.lost &&
        member?.role === "BUYER"
      ) {
        void client.invalidateQueries({ queryKey: WISH_IDS_KEY });
      }
    },
  });
}
