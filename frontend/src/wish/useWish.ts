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
  WISH_IDS_KEY,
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

/** 내가 찜한 상품 번호 집합. 비로그인이나 비소비자, 세션이 끝난 상태에서는 비어 있다. */
export function useWishIds() {
  const member = useMember();
  const { token, lost } = useNotificationSession();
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
  const { token } = useNotificationSession();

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
    onMutate: async ({ productId, wish }) => {
      setWishNotice(client, null);
      await client.cancelQueries({ queryKey: WISH_IDS_KEY });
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
    onError: (error, { productId }, context) => {
      if (error.code === "UNAUTHORIZED" || error.code === "FORBIDDEN") {
        loseSession(client, error.code);
      } else if (context && member?.role === "BUYER") {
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
  });
}
