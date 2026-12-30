import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { tokenOf } from "../api/auth";
import type { Cart, CartItem, Token } from "../api/cart";
import type { ApiError } from "../api/client";
import { CART_KEY, cartQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { useNotificationSession } from "../notification/useNotificationSession";

/** 소비자의 장바구니. 이 탭의 세션이 끝났으면 lost에 까닭이 있고, 앞서 받은 것도 주지 않는다. */
export function useCart(buyerId: number) {
  const { token, lost } = useNotificationSession();
  const { data, error, refetch } = useQuery({
    ...cartQuery(buyerId, token),
    enabled: !lost,
  });
  return { cart: lost ? undefined : data, error, refetch, lost };
}

export type Change = {
  send: (token: Token) => Promise<Cart>;
  /** 답이 오기 전에 먼저 보여 줄 모습. */
  preview?: (items: CartItem[]) => CartItem[];
};

/** 장바구니를 바꾸는 일과 주문은 누른 순서대로 하나씩 보낸다. 함께 보내면 먼저 누른 수량이 나중에 저장될 수 있다. */
export const CART_WORK = {
  mutationKey: ["cart"],
  scope: { id: "cart" },
  // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
  networkMode: "always",
} as const;

export function useCartChange() {
  const client = useQueryClient();
  const member = useMember();
  return useMutation<Cart, ApiError, Change>({
    ...CART_WORK,
    // 다른 탭에서 로그인하거나 계정이 바뀌었으면 그 사람의 장바구니를 건드리지 않는다. 누구인지 아직 모르면 화면도 아무 이름을
    // 보이지 않았으니, 지금 로그인한 사람의 것으로 보낸다.
    mutationFn: async ({ send }) =>
      send(
        await tokenOf(member === undefined ? undefined : (member?.id ?? null)),
      ),
    onMutate: async ({ preview }) => {
      // 바꾸기 전에 물은 답이 늦게 와서 되돌려 놓지 않게 한다.
      await client.cancelQueries({ queryKey: CART_KEY });
      if (preview) {
        client.setQueriesData<Cart>(
          { queryKey: CART_KEY },
          (cart) => cart && { items: preview(cart.items) },
        );
      }
    },
    onSuccess: async (cart) => {
      // 뒤에 보낼 것이 남았으면 이 답은 화면보다 옛것이다.
      if (client.isMutating(CART_WORK) > 1) return;
      await client.cancelQueries({ queryKey: CART_KEY });
      client.setQueriesData<Cart>({ queryKey: CART_KEY }, cart);
    },
    // 먼저 바꿔 보인 것을 서버의 것으로 되돌린다.
    onError: () => void client.invalidateQueries({ queryKey: CART_KEY }),
  });
}
