import {
  readMyOrdersWithGuard as readWithGuard,
  type ReadMyOrdersOptions as ReadOptions,
} from "../order/myOrdersGuard";
import { fetchMe } from "./auth";
import type { Token } from "./cart";
import {
  ApiError,
  csrfHeader,
  get,
  put,
  readCsrfCookie,
  remove,
} from "./client";

/** 내가 찜한 상품 번호 목록. 최근 찜한 순이다. */
export type WishIds = { productIds: number[] };

/** 찜한 상품 하나. */
export type WishItem = {
  productId: number;
  name: string;
  imageUrl: string;
  companyNickname: string;
  currentPrice: number;
  wishedPrice: number;
  /** 찜할 때보다 가격이 내렸으면 내린 금액, 같거나 올랐으면 0. */
  priceDrop: number;
  soldOut: boolean;
  wishedAt: string;
};

export type WishList = { items: WishItem[] };

function readWishWithGuard<T>(
  buyerId: number,
  path: string,
  options: ReadOptions,
) {
  return readWithGuard(
    buyerId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) => get<T>(path, signal),
      createError: (code, message) => new ApiError(code, message),
    },
    options,
  );
}

/** 읽기 전후에 buyerId의 세션이 그대로인지 확인해 다른 계정의 하트가 남지 않게 한다. */
export const fetchWishIds = (buyerId: number, options: ReadOptions) =>
  readWishWithGuard<WishIds>(buyerId, "/wishes/ids", options);

export const fetchWishes = (buyerId: number, options: ReadOptions) =>
  readWishWithGuard<WishList>(buyerId, "/wishes", options);

export const addWish = (productId: number, token: Token) =>
  put<null>(`/wishes/${productId}`, undefined, token);

export const removeWish = (productId: number, token: Token) =>
  remove<null>(`/wishes/${productId}`, token);
