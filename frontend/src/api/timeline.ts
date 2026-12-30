import { get, post, remove } from "./client";
const key = "/admin/timeline/key";
export const readTimelineKey = () => get<boolean>(key);
export const saveTimelineKey = (value: string) => post<void>(key, { value });
export const deleteTimelineKey = () => remove<void>(key);
export type Caption = { offsetMs: number; maskedText: string };
export const readCaptions = (id: number, reason: string) =>
  post<Caption[]>(`/admin/timeline/${id}/captions`, { reason });
export type TimelineSettings = {
  enabled: boolean;
  autoSwitch: boolean;
  stopReason: "UNAVAILABLE" | "LIMIT" | "FAILED" | null;
};
export const readTimelineSettings = (id: number) =>
  get<TimelineSettings>(`/broadcasts/${id}/timeline/settings`);
export const setTimeline = (
  id: number,
  enabled: boolean,
  autoSwitch: boolean,
) => post<void>(`/broadcasts/${id}/timeline/settings`, { enabled, autoSwitch });
