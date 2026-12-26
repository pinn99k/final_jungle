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
};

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
