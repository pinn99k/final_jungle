import { get, post, put, remove } from "./client";

/** 담은 것 하나. 이름, 가격, 재고는 지금 상품의 것이다. */
export type CartItem = {
  optionId: number;
  productId: number;
  name: string;
  /** 고른 색과 크기. "아이보리 / M". 나누지 않고 파는 상품이면 null. */
  optionName: string | null;
  imageUrl: string;
  price: number;
  stock: number;
  quantity: number;
  /** 이 방송에서 산 것으로 주문할 수 있으면 그 방송. */
  broadcast: { id: number; title: string; onAir: boolean } | null;
};

/** 남은 것보다 많이 담았으면 주문할 수 없다. */
export const canOrder = ({ stock, quantity }: CartItem) => stock >= quantity;

/** 바꾸는 요청도 모두 바뀐 장바구니 전체를 답한다. */
export type Cart = { items: CartItem[] };

export const fetchCart = () => get<Cart>("/cart");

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
