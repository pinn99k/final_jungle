import { createContext } from "react";
import type { WarningRecord } from "../api/admin";
export const WarningContext = createContext<
  Map<number, WarningRecord[]> | undefined
>(undefined);

export function groupWarnings(data: WarningRecord[] | string | undefined) {
  if (!Array.isArray(data)) return;
  const groups = new Map<number, WarningRecord[]>();
  for (const warning of data) {
    const group = groups.get(warning.broadcastId) ?? [];
    group.push(warning);
    groups.set(warning.broadcastId, group);
  }
  return groups;
}
