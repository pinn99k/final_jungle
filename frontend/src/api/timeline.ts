import { get, post, remove } from "./client";
const key = "/admin/timeline/key";
export const readTimelineKey = () => get<boolean>(key);
export const saveTimelineKey = (value: string) => post<void>(key, { value });
export const deleteTimelineKey = () => remove<void>(key);
export type Caption = { offsetMs: number; maskedText: string };
export const readCaptions = (id: number, reason: string) =>
  post<Caption[]>(`/admin/timeline/${id}/captions`, { reason });
export type TimelineAnalysis = {
  offsetMs: number;
  productId: number | null;
  topics: string[];
  action: "START" | "SWITCH" | "END" | "NONE" | "LATE";
};
export type TimelineSettings = {
  enabled: boolean;
  autoSwitch: boolean;
  stopReason: "UNAVAILABLE" | "LIMIT" | "FAILED" | null;
  revision: string;
  speechAvailable: boolean;
  topics: string[];
  analyzing: boolean;
  waiting: number;
  lastCaptionMs: number | null;
  lastExcludedMs: number | null;
  lastAnalysis: TimelineAnalysis | null;
};
const timeline = (id: number) => `/broadcasts/${id}/timeline`;
export const readTimelineSettings = (id: number) =>
  get<TimelineSettings>(`${timeline(id)}/settings`);
export const setTimeline = (id: number, enabled: boolean, revision: string) =>
  post<void>(`${timeline(id)}/settings`, {
    enabled,
    autoSwitch: false,
    revision,
  });
