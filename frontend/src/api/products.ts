import { get, postFiles } from "./client";

/** 내가 올린 상품 하나. */
export type MyProduct = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  stock: number;
};

export const fetchMyProducts = () => get<MyProduct[]>("/products/mine");

export type NewProduct = {
  name: string;
  price: number;
  stock: number;
  material: string;
  care: string;
  sizeGuide: string;
  /** 목록에 없으면 null. */
  kindId: number | null;
  color: string | null;
  tags: string[];
};

/** 상품을 올릴 때 고르는 목록. */
export type ProductChoices = {
  kinds: { id: number; domain: string; name: string }[];
  colors: string[];
};

export const fetchProductChoices = () =>
  get<ProductChoices>("/products/choices");

/** image는 1MB가 넘지 않는 JPEG이다. */
export function addProduct(product: NewProduct, image: Blob) {
  const parts = new FormData();
  parts.append(
    "product",
    new Blob([JSON.stringify(product)], { type: "application/json" }),
  );
  parts.append("image", image, "photo.jpg");
  return postFiles<MyProduct>("/products", parts);
}
