import { skipToken, useQuery } from "@tanstack/react-query";
import { useLayoutEffect } from "react";
import { notificationSessionQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { watchSessionChange } from "../auth/sessionSync";
import { clearTabMemory, openTabMemory } from "../ui/tabMemory";

export function TabMemorySession() {
  const member = useMember();
  const owner = member === undefined ? undefined : (member?.id ?? null);
  const { data } = useQuery({
    ...notificationSessionQuery,
    queryFn: skipToken,
  });
  useLayoutEffect(() => {
    if (data?.lost) clearTabMemory();
    else if (owner !== undefined) openTabMemory(owner);
    return watchSessionChange(clearTabMemory);
  }, [owner, data?.lost]);
  return null;
}
