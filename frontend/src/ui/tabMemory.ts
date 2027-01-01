import { useSyncExternalStore } from "react";
type Owner = number | null;
type Kind = "notices" | "searches";
type Memory = { owner: Owner; notices: string[]; searches: string[] };
const KEY = "salgu.tab-memory";
const listeners = new Set<() => void>();
let current: Memory | undefined;

function publish(next?: Memory) {
  current = next;
  listeners.forEach((handler) => handler());
}

export function clearTabMemory() {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    /* 저장소가 막힌 경우에도 이 탭의 화면에서는 즉시 지운다. */
  }
  publish();
}

function list(values: unknown) {
  if (!Array.isArray(values)) return [];
  return [
    ...new Set(
      values.filter(
        (value): value is string =>
          typeof value === "string" && value.length <= 100 && !!value.trim(),
      ),
    ),
  ];
}

/** 회원 조회가 끝난 뒤에만 복원한다. 비로그인과 회원, 다른 회원의 기록을 섞지 않는다. */
export function openTabMemory(owner: Owner) {
  if (current?.owner === owner) return;
  try {
    const stored = JSON.parse(sessionStorage.getItem(KEY) ?? "null");
    if (stored?.owner === owner) {
      publish({
        owner,
        notices: list(stored.notices),
        searches: list(stored.searches),
      });
      return;
    }
  } catch {
    /* 읽지 못한 기록은 보여 주지 않는다. */
  }
  clearTabMemory();
  publish({ owner, notices: [], searches: [] });
}

function subscribe(handler: () => void) {
  listeners.add(handler);
  return () => {
    listeners.delete(handler);
  };
}
const snapshot = () => current;
const EMPTY: readonly string[] = [];

export function useTabMemory(kind: Kind) {
  const memory = useSyncExternalStore(subscribe, snapshot);
  return {
    enabled: !!memory,
    entries: memory?.[kind] ?? EMPTY,
    save: (values: readonly string[]) => {
      // 창을 연 뒤 계정이 바뀌었으면 예전 창의 저장을 무시한다.
      if (!memory || memory !== current) return;
      const next = { ...memory, [kind]: list(values) };
      try {
        sessionStorage.setItem(KEY, JSON.stringify(next));
      } catch {
        /* 저장이 막힌 브라우저에서는 이 탭의 메모리에서만 쓴다. */
      }
      publish(next);
    },
  };
}
