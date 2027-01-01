import { get } from "./client";
import type { ProductSummary } from "./products";

export type PublicShow = {
  id: number;
  title: string;
  companyId: number;
  companyNickname: string;
  hostId: number;
  hostNickname: string;
  startedAt: string;
  endedAt: string | null;
  imageUrl: string | null;
  productCount: number;
};

export type PublicProfile = {
  nickname: string;
  role: "COMPANY" | "SHOWHOST";
  broadcasts: PublicShow[];
  products: Omit<ProductSummary, "broadcastId">[];
  nextBefore: number | null;
  remainingVersion: string | null;
};

export const fetchReplays = (productId?: number) =>
  get<PublicShow[]>(
    `/broadcasts/replays${productId !== undefined ? "?productId=" + productId : ""}`,
  );

export const fetchProfile = (id: number, before: number | null) =>
  get<PublicProfile>(
    `/profiles/${id}${before !== null ? "?before=" + before : ""}`,
  );
