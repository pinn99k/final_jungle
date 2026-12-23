import { create } from "zustand";
import type { Connection } from "./realtime";

type Chat = { type: "chat"; id: string; name: string; text: string };
type Alert = {
  type: "alert";
  id: string;
  viewerMessage: string;
  buyerMessage: string;
};
// 화면에서만 쓰는 이름이다. 서버 형식은 #93에서 정한다.
export type HostWarning = {
  type: "warning";
  id: string;
  quote: string;
  reason: string;
  suggestion: string;
};
export type LiveEvent = Chat | Alert | HostWarning;

const MAX_CHATS = 200;

type LiveState = {
  connection: Connection;
  chats: Chat[];
  /** 아직 '확인'을 누르지 않은 시청자 안내. 마지막이 가장 최근이다. */
  alerts: Alert[];
  /** 아직 '확인'을 누르지 않은 쇼호스트 경고. 마지막이 가장 최근이다. */
  warnings: HostWarning[];
  /** 확인한 안내와 경고의 id. 같은 것이 다시 와도 또 띄우지 않는다. */
  confirmedIds: string[];
  receive: (event: LiveEvent) => void;
  confirm: (id: string) => void;
  setConnection: (connection: Connection) => void;
  reset: () => void;
};

const empty = {
  connection: "connecting" as const,
  chats: [],
  alerts: [],
  warnings: [],
  confirmedIds: [],
};

// 재연결 뒤 같은 것이 다시 와도 한 번만 보인다.
function append<T extends { id: string }>(list: T[], item: T) {
  return list.some(({ id }) => id === item.id) ? list : [...list, item];
}

// 서버가 밀어 주는 값만 둔다. 상품처럼 요청해서 받는 값은 src/api/에 둔다.
export const useLiveStore = create<LiveState>((set) => ({
  ...empty,
  receive: (event) =>
    set((state) => {
      if (state.confirmedIds.includes(event.id)) return state;
      switch (event.type) {
        case "chat":
          return { chats: append(state.chats, event).slice(-MAX_CHATS) };
        case "alert":
          return { alerts: append(state.alerts, event) };
        case "warning":
          return { warnings: append(state.warnings, event) };
      }
    }),
  confirm: (id) =>
    set((state) => ({
      alerts: state.alerts.filter((alert) => alert.id !== id),
      warnings: state.warnings.filter((warning) => warning.id !== id),
      confirmedIds: [...state.confirmedIds, id],
    })),
  setConnection: (connection) => set({ connection }),
  reset: () => set(empty),
}));
