import { Client, ReconnectionTimeMode, TickerStrategy } from "@stomp/stompjs";
import { CSRF_HEADER, csrfToken } from "../api/csrf";

/** 서버가 보내는 모든 실시간 메시지의 겉모양. 연동 계약 v0 4.2를 따른다. */
export type RealtimeMessage = {
  type: string;
  broadcastId: number;
  timestamp: string;
  data: unknown;
};

/** member는 로그인한 연결이고, 이때만 쇼호스트 경고 같은 개인 알림을 받는다. */
export type Connection = "connecting" | "guest" | "member" | "lost";

type Options = {
  onMessage: (message: RealtimeMessage) => void;
  onChange: (connection: Connection) => void;
};

const HEARTBEAT_MS = 10_000;
const CONNECT_TIMEOUT_MS = 10_000;

/** 방송 하나의 실시간 연결. 채팅, 딜, 안내 화면이 이 연결 하나를 같이 쓴다. */
export function openRealtime(
  broadcastId: string,
  { onMessage, onChange }: Options,
) {
  const topics = ["chat", "deal", "alerts"].map(
    (name) => `/sub/broadcast/${broadcastId}/${name}`,
  );

  // 떠난 화면의 마지막 소식이 다음 방송 화면에 섞이지 않게 한다.
  let closed = false;
  let token = "";

  const client = new Client({
    brokerURL: `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws`,
    beforeConnect: async () => {
      token = await csrfToken();
      client.connectHeaders = { [CSRF_HEADER]: token };
    },
    heartbeatIncoming: HEARTBEAT_MS,
    heartbeatOutgoing: HEARTBEAT_MS,
    // 브라우저는 가려진 탭의 타이머를 늦춘다. 신호가 늦으면 서버가 연결을 끊으므로 늦춰지지 않는 Worker에서 보낸다.
    heartbeatStrategy: TickerStrategy.Worker,
    // 서버가 대답 없이 멈추면 브라우저는 닫기 인사를 기다리느라 끊긴 것을 한참 늦게 알린다. 기다리지 않고 바로 버린다.
    discardWebsocketOnCommFailure: true,
    connectionTimeout: CONNECT_TIMEOUT_MS,
    // 서버가 다시 켜질 때 모두가 같은 순간에 몰리지 않게 사람마다 다르게 기다린다.
    reconnectDelay: 1_000 + Math.random() * 2_000,
    reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
    maxReconnectDelay: 30_000,
    onConnect: ({ headers }) => {
      // 서버가 로그인한 사람으로 볼 때만 준다. 비로그인이 개인 알림을 구독하면 연결이 끊긴다.
      const loggedIn = Boolean(headers["user-name"]);
      const mine = loggedIn ? ["/user/queue/alerts"] : [];
      [...topics, ...mine].forEach((topic) =>
        client.subscribe(topic, ({ body }) => {
          if (!closed) onMessage(JSON.parse(body) as RealtimeMessage);
        }),
      );
      onChange(loggedIn ? "member" : "guest");
    },
    onWebSocketClose: () => {
      if (!closed) onChange("lost");
    },
    onStompError: ({ headers }) => {
      console.error("실시간 연결 거부:", headers.message);
      // 연결된 뒤의 FORBIDDEN은 볼 수 없는 주소를 요청한 것이라 다시 붙어도 또 거부된다.
      // 연결 전의 FORBIDDEN은 그사이 CSRF 토큰이 바뀐 것이라 다시 붙으면 된다.
      if (headers.message === "FORBIDDEN" && client.connected) {
        void client.deactivate();
      }
    },
  });
  client.activate();

  // 누구인지는 연결할 때 한 번 정해진다. 다른 탭에서 로그인하고 돌아왔으면 토큰이 바뀌어 있으므로 다시 붙는다.
  const reconnectIfLoginChanged = async () => {
    if (document.hidden || !client.connected) return;
    if ((await csrfToken()) !== token) client.forceDisconnect();
  };
  document.addEventListener("visibilitychange", reconnectIfLoginChanged);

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
    close: () => {
      closed = true;
      document.removeEventListener("visibilitychange", reconnectIfLoginChanged);
      void client.deactivate();
    },
  };
}
