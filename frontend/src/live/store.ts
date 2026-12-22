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
  chats: Chat[];
  alert: Alert | null;
  purchased: boolean;
  receive: (event: LiveEvent) => void;
  markPurchased: () => void;
  reset: () => void;
};

const empty = { chats: [], alert: null, purchased: false };

// 서버가 밀어 주는 값만 둔다. 상품처럼 요청해서 받는 값은 src/api/에 둔다.
export const useLiveStore = create<LiveState>((set) => ({
  ...empty,
  receive: (event) =>
    set((state) => {
      if (event.type === "alert") return { alert: event };
      // 재연결 뒤 같은 채팅이 다시 와도 한 번만 보인다.
      if (state.chats.some((chat) => chat.id === event.id)) return state;
      return { chats: [...state.chats, event].slice(-MAX_CHATS) };
    }),
  markPurchased: () => set({ purchased: true }),
  reset: () => set(empty),
}));
