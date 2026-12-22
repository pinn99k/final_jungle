import { create } from "zustand";

type Chat = { type: "chat"; id: string; name: string; text: string };
type Alert = {
  type: "alert";
  id: string;
  viewerMessage: string;
  buyerMessage: string;
};
export type LiveEvent = Chat | Alert;

const MAX_CHATS = 200;

type LiveState = {
  /** 실시간 연결이 살아 있는지. 끊기면 시청 화면이 다시 연결 중으로 바뀐다. */
  connected: boolean;
  chats: Chat[];
  /** 아직 '확인'을 누르지 않은 안내. 마지막이 가장 최근이다. */
  alerts: Alert[];
  /** 확인한 안내의 id. 같은 안내가 다시 와도 또 띄우지 않는다. */
  confirmedIds: string[];
  purchased: boolean;
  receive: (event: LiveEvent) => void;
  confirmAlert: (id: string) => void;
  setConnected: (connected: boolean) => void;
  markPurchased: () => void;
  reset: () => void;
};

const empty = {
  connected: true,
  chats: [],
  alerts: [],
  confirmedIds: [],
  purchased: false,
};

// 서버가 밀어 주는 값만 둔다. 상품처럼 요청해서 받는 값은 src/api/에 둔다.
export const useLiveStore = create<LiveState>((set) => ({
  ...empty,
  // 재연결 뒤 같은 채팅이나 안내가 다시 와도 한 번만 보인다.
  receive: (event) =>
    set((state) => {
      if (event.type === "alert") {
        const seen =
          state.confirmedIds.includes(event.id) ||
          state.alerts.some((alert) => alert.id === event.id);
        return seen ? state : { alerts: [...state.alerts, event] };
      }
      if (state.chats.some((chat) => chat.id === event.id)) return state;
      return { chats: [...state.chats, event].slice(-MAX_CHATS) };
    }),
  confirmAlert: (id) =>
    set((state) => ({
      alerts: state.alerts.filter((alert) => alert.id !== id),
      confirmedIds: [...state.confirmedIds, id],
    })),
  setConnected: (connected) => set({ connected }),
  markPurchased: () => set({ purchased: true }),
  reset: () => set(empty),
}));
