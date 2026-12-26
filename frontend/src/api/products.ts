import { get } from "./client";

/** 내가 올린 상품 하나. */
export type MyProduct = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
};

export const fetchMyProducts = () => get<MyProduct[]>("/products/mine");
