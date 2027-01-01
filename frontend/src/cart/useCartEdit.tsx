import { useMember } from "../auth/member";
import { clearSoldOut } from "./clearSoldOut";
import { type ReactNode, useState } from "react";
import {
  fetchCart,
  addToCart,
  type CartItem,
  changeQuantity,
  removeFromCart,
} from "../api/cart";
import type { ApiError } from "../api/client";
import { withOption } from "../products/optionChoice";
import { BAR_ACTION } from "../ui/Bar";
import { type Change, useCartChange } from "./useCart";

/** 장바구니 화면 아래의 띠에 알릴 것. */
export type News = { text: string; action?: ReactNode };

const MEMBER_CHANGED: News = {
  text: "다른 탭에서 계정이 바뀌어 바꾸지 않았어요. 화면을 새로 고쳐 주세요",
};

/** 장바구니 화면에서 수량을 바꾸고, 빼고, 되돌린다. */
export function useCartEdit() {
  const me = useMember();
  const [clearing, setClearing] = useState(false);
  const { mutateAsync } = useCartChange();
  const [news, setNews] = useState<News>();

  const send = (change: Change) =>
    void mutateAsync(change).catch(({ code }: ApiError) =>
      setNews(
        code === "FORBIDDEN"
          ? MEMBER_CHANGED
          : { text: "바꾸지 못했어요. 다시 해 주세요" },
      ),
    );
  const putBack = (item: CartItem) => {
    const { optionId, broadcast, quantity } = item;
    const name = withOption(item.name, item.optionName);
    void mutateAsync({
      send: (token) =>
        addToCart(
          { optionId, broadcastId: broadcast?.id ?? null, quantity },
          token,
        ),
    }).then(
      () => setNews({ text: `'${name}' 상품을 다시 담았어요` }),
      ({ code }: ApiError) =>
        setNews(
          code === "FORBIDDEN"
            ? MEMBER_CHANGED
            : {
                text:
                  code === "CART_FULL"
                    ? "20가지가 모두 차서 되돌리지 못했어요"
                    : `'${name}' 상품을 되돌리지 못했어요. 다시 눌러 주세요`,
                action: undo(item),
              },
        ),
    );
  };
  const undo = (item: CartItem) => (
    <button type="button" onClick={() => putBack(item)} className={BAR_ACTION}>
      되돌리기
    </button>
  );

  return {
    news,
    setNews,
    clearing,
    clearUnavailable: async (shown: CartItem[]) => {
      if (!me || clearing) return;
      setClearing(true);
      setNews(undefined);
      let removed = 0;
      try {
        await mutateAsync({
          send: async (token) => {
            const latest = await fetchCart(me.id, {
              expectedToken: token["X-XSRF-TOKEN"],
            });
            const result = await clearSoldOut(shown, latest, (id) =>
              removeFromCart(id, token),
            );
            removed = result.count;
            return result.cart;
          },
        });
        setNews({
          text: removed
            ? `품절 상품 ${removed}가지를 뺐어요.`
            : "품절 상품이 바뀌어 장바구니를 다시 확인했어요.",
        });
      } catch (error) {
        setNews(
          (error as ApiError).code === "FORBIDDEN"
            ? MEMBER_CHANGED
            : {
                text: "품절 상품 정리를 마치지 못했어요. 남은 목록을 확인해 주세요.",
              },
        );
      } finally {
        setClearing(false);
      }
    },
    changeQuantity: ({ optionId }: CartItem, quantity: number) =>
      send({
        send: (token) => changeQuantity(optionId, quantity, token),
        preview: (items) =>
          items.map((item) =>
            item.optionId === optionId ? { ...item, quantity } : item,
          ),
      }),
    remove: (item: CartItem) => {
      setNews({
        text: `'${withOption(item.name, item.optionName)}' 상품을 뺐어요`,
        action: undo(item),
      });
      send({
        send: (token) => removeFromCart(item.optionId, token),
        preview: (items) =>
          items.filter(({ optionId }) => optionId !== item.optionId),
      });
    },
  };
}
