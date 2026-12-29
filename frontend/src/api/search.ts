import { get, post } from "./client";

/**
 * similar는 찾는 것과 똑같지는 않은 상품이고, 그 가운데 opposite는 찾는 것과 반대인 상품("롱패딩"에 숏패딩)이다. broadcastId는 이 상품을 파는 방송 중인 방송이고, 없으면 null.
 * reason은 왜 나왔는지 한 줄이다.
 */
export type FoundProduct = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  soldOut: boolean;
  similar: boolean;
  opposite: boolean;
  reason: string;
  broadcastId: number | null;
};

/** 크게 틀 방송. playbackUrl은 영상 없이 켠 방송이면 null. */
export type FoundLive = {
  broadcastId: number;
  title: string;
  hostNickname: string;
  playbackUrl: string | null;
  product: FoundProduct;
};

export type SearchResult = {
  /** 고른 결과를 알릴 때 쓰는 이 검색의 번호. 이어서 본 것이면 null. */
  id: string | null;
  /** SIMILAR는 똑같은 것이 없어 비슷한 것을 준 것이다. 화면은 이것을 먼저 알린다. */
  match: "EXACT" | "SIMILAR" | "NONE";
  /** 알아듣지 못해 빼고 찾은 말을 알리는 글. */
  ignored: string | null;
  /** 찾는 것이 하나도 없어 다른 것을 준다고 알리는 글. */
  missing: string | null;
  live: FoundLive | null;
  products: FoundProduct[];
  /** 이어서 볼 때 그대로 돌려보내는 자리. 더 없으면 null. */
  next: string | null;
};

export const LONGEST_SENTENCE = 100;

/** after는 앞서 받은 next다. 처음 찾으면 null. */
export const searchBySentence = (sentence: string, after: string | null) =>
  get<SearchResult>(
    `/search?${new URLSearchParams({ q: sentence, ...(after && { after }) })}`,
  );

/** 찾은 결과에서 들어간 방송을 남긴다. */
export const chooseFound = (searchId: string, broadcastId: number) =>
  post<null>(`/search/${searchId}/choice`, { broadcastId });
