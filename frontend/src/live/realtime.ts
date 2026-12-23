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
  /** 보는 동안 로그인이 풀렸을 때. 시청과 채팅 읽기는 비로그인으로 이어진다. */
  onLoginExpired?: () => void;
  onMessage: (message: RealtimeMessage) => void;
  onConnectedChange: (connected: boolean) => void;
  /** 로그인(#95) 전 로컬 확인용. 운영 서버는 이 값을 읽지 않는다. */
  devMemberId?: string;
};

const HEARTBEAT_MS = 10_000;
const MY_ALERTS = "/user/queue/alerts";

/** 방송 하나의 실시간 연결. 채팅, 딜, 안내 화면이 이 연결 하나를 같이 쓴다. */
export function openRealtime(broadcastId: string, options: Options) {
  const { onMessage, onConnectedChange, personalAlerts, devMemberId } = options;
  let topics = ["chat", "deal", "alerts"].map(
    (name) => `/sub/broadcast/${broadcastId}/${name}`,
  );
  if (personalAlerts) topics.push(MY_ALERTS);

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
      const code = headers.message;
      console.error("실시간 연결 거부:", code);
      if (code === "UNAUTHORIZED") {
        // 개인 알림만 빼고 자동으로 다시 붙는다.
        topics = topics.filter((topic) => topic !== MY_ALERTS);
        options.onLoginExpired?.();
      } else if (code === "FORBIDDEN") {
        // 볼 수 없는 주소를 요청했다. 다시 붙어도 또 거부된다.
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
