import type { CurrentProduct } from "./broadcasts";
import { get, post } from "./client";

export type Chapter = {
  productId: number;
  topic: string;
  offsetMs: number;
  manual: boolean;
};

export type TimelineHistory = {
  marks: Chapter[];
  introductions: CurrentProduct[];
};
const marks = (id: number) => `/broadcasts/${id}/timeline/marks`;
export const readChapters = (id: number) => get<TimelineHistory>(marks(id));
export const saveChapter = (
  id: number,
  edit: { productId: number; topic: string } & (
    { eventId: number; revision: string } | { original: Chapter }
  ),
) => post<Chapter>(marks(id), edit);
export const removeChapter = (id: number, original: Chapter) =>
  post<void>(`${marks(id)}/remove`, original);
