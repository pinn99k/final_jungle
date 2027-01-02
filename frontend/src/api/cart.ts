import {
  readMyOrdersWithGuard as readWithGuard,
  type ReadMyOrdersOptions as ReadOptions,
} from "../order/myOrdersGuard";
import { fetchMe } from "./auth";
import {
  ApiError,
  csrfHeader,
  get,
  post,
  put,
  readCsrfCookie,
  remove,
} from "./client";

/** 담은 것 하나. 이름, 가격, 재고는 지금 상품의 것이다. */
export type CartItem = {
  optionId: number;
  productId: number;
  name: string;
  /** 파는 기업. 배포 중에는 이 칸이 없는 옛 응답이 올 수 있다. */
  companyNickname?: string | null;
  /** 고른 색과 크기. 나누지 않고 파는 상품이면 null. */
  optionName: string | null;
  imageUrl: string;
  price: number;
  stock: number;
  quantity: number;
  /** 이 방송에서 산 것으로 주문할 수 있으면 그 방송. */
  broadcast: {
    id: number;
    title: string;
    onAir: boolean;
    /** 진행한 쇼호스트. 파는 기업이 직접 진행했으면 null. 옛 응답에는 없다. */
    hostNickname?: string | null;
  } | null;
};

/** 남은 것보다 많이 담았으면 주문할 수 없다. */
export const canOrder = ({ stock, quantity }: CartItem) => stock >= quantity;

/** 바꾸는 요청도 모두 바뀐 장바구니 전체를 답한다. */
export type Cart = { items: CartItem[] };

/** 읽기 전후에 buyerId의 세션이 그대로인지 확인한다. 내 주문(orders.ts)과 같은 방법이다. */
export const fetchCart = (buyerId: number, options: ReadOptions) =>
  readWithGuard(
    buyerId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) => get<Cart>("/cart", signal),
      createError: (code, message) => new ApiError(code, message),
    },
    options,
  );

export type CartAdd = {
  optionId: number;
  /** 방송을 보면서 담았으면 그 방송. */
  broadcastId: number | null;
  quantity: number;
};

/** 누구의 장바구니를 바꾸려는지 확인한 토큰. tokenOf가 준다. */
export type Token = Record<string, string>;

/** 이미 담은 것이면 수량을 그대로 둔다. */
export const addToCart = (item: CartAdd, token: Token) =>
  post<Cart>("/cart", item, token);

export const changeQuantity = (
  optionId: number,
  quantity: number,
  token: Token,
) => put<Cart>(`/cart/${optionId}`, { quantity }, token);

export const removeFromCart = (optionId: number, token: Token) =>
  remove<Cart>(`/cart/${optionId}`, token);
