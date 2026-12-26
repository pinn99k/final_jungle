import { get } from "./client";

export type BroadcastStatus = "SCHEDULED" | "LIVE" | "ENDED";

export type Broadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  startedAt: string | null;
};

export const fetchBroadcast = (id: number) =>
  get<Broadcast>(`/broadcasts/${id}`);
