import { Client, ReconnectionTimeMode } from "@stomp/stompjs";

/** 서버가 보내는 모든 실시간 메시지의 겉모양. 연동 계약 v0 4.2를 따른다. */
export type RealtimeMessage = {
  type: string;
  broadcastId: number;
  timestamp: string;
  data: unknown;
};

type Options = {
  /** 로그인했을 때만 켠다. 비로그인이 개인 알림을 구독하면 서버가 연결을 끊는다. */
  personalAlerts?: boolean;
  onMessage: (message: RealtimeMessage) => void;
  onConnectedChange: (connected: boolean) => void;
  /** 로그인(#95) 전 로컬 확인용. 운영 서버는 이 값을 읽지 않는다. */
  devMemberId?: string;
};

const HEARTBEAT_MS = 10_000;

/** 방송 하나의 실시간 연결. 채팅, 딜, 안내 화면이 이 연결 하나를 같이 쓴다. */
export function openRealtime(broadcastId: string, options: Options) {
  const { onMessage, onConnectedChange, personalAlerts, devMemberId } = options;
  const topics = ["chat", "deal", "alerts"].map(
    (name) => `/sub/broadcast/${broadcastId}/${name}`,
  );
  if (personalAlerts) topics.push("/user/queue/alerts");

  const client = new Client({
    brokerURL: `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws`,
    connectHeaders: devMemberId ? { "X-Dev-Member-Id": devMemberId } : {},
    heartbeatIncoming: HEARTBEAT_MS,
    heartbeatOutgoing: HEARTBEAT_MS,
    // 서버가 다시 켜질 때 모두가 같은 순간에 몰리지 않게 사람마다 다르게 기다린다.
    reconnectDelay: 1_000 + Math.random() * 2_000,
    reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
    maxReconnectDelay: 30_000,
    onConnect: () => {
      topics.forEach((topic) =>
        client.subscribe(topic, ({ body }) =>
          onMessage(JSON.parse(body) as RealtimeMessage),
        ),
      );
      onConnectedChange(true);
    },
    onWebSocketClose: () => onConnectedChange(false),
    onStompError: ({ headers }) => {
      // 권한이 없어 거부된 연결은 다시 붙어도 또 거부된다.
      const code = headers.message;
      console.error("실시간 연결 거부:", code);
      if (code === "UNAUTHORIZED" || code === "FORBIDDEN") {
        void client.deactivate();
      }
    },
  });
  client.activate();

  return {
    /** 끊겨 있으면 보내지 않고 false를 돌려준다. */
    sendChat: (message: string) => {
      if (!client.connected) return false;
      client.publish({
        destination: `/pub/broadcast/${broadcastId}/chat`,
        body: JSON.stringify({ message }),
      });
      return true;
    },
    close: () => client.deactivate(),
  };
}
