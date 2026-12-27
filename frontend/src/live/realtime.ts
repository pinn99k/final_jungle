import { Client, ReconnectionTimeMode, TickerStrategy } from "@stomp/stompjs";
import { csrfHeader } from "../api/client";

/** 서버가 먼저 보내는 소식. 종류와 data의 모양은 docs/api.md 6장에 있다. */
export type News = { type: string; broadcastId: number; data: unknown };

export type Connection = "connecting" | "open" | "lost";

type Options = {
  onNews: (news: News) => void;
  onChange: (connection: Connection) => void;
  /** 듣기가 시작됐다. 끊겼다 이어질 때마다 불린다. 이때 읽어야 놓치는 소식이 없다. */
  onListening: () => void;
};

const HEARTBEAT_MS = 10_000;
const CONNECT_TIMEOUT_MS = 10_000;

/** 방송 하나의 실시간 연결. */
export function openRealtime(
  broadcastId: number,
  { onNews, onChange, onListening }: Options,
) {
  // 떠난 화면의 마지막 소식이 다음 방송 화면에 섞이지 않게 한다.
  let closed = false;

  const client = new Client({
    brokerURL: `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws`,
    // 다시 이을 때도 불린다. 로그인과 로그아웃으로 바뀐 토큰을 그때마다 새로 읽는다.
    beforeConnect: async () => {
      client.connectHeaders = await csrfHeader();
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
      const receive = ({ body }: { body: string }) => {
        if (closed) return;
        const news = JSON.parse(body) as News;
        // 개인 소식은 내가 연 모든 창에 온다. 다른 방송의 것은 그 방송을 연 창이 쓴다.
        if (news.broadcastId === broadcastId) onNews(news);
      };
      const destinations = [`/sub/broadcasts/${broadcastId}`];
      // 서버가 로그인한 사람으로 볼 때만 이름을 준다. 비로그인이 개인 소식을 들으려 하면 연결이 끊긴다.
      if (headers["user-name"]) destinations.push("/user/queue/notices");
      // 서버는 두 요청을 나란히 처리한다. 둘 다 시작됐다는 답을 받아야 듣기가 시작된 것이다.
      let waiting = destinations.length;
      for (const destination of destinations) {
        const receipt = crypto.randomUUID();
        client.watchForReceipt(receipt, () => {
          waiting -= 1;
          if (waiting === 0 && !closed) onListening();
        });
        client.subscribe(destination, receive, { receipt });
      }
      onChange("open");
    },
    onWebSocketClose: () => {
      if (!closed) onChange("lost");
    },
    onStompError: ({ headers }) => {
      console.error("실시간 연결 거부:", headers.message);
      // 이어진 뒤의 거부는 볼 수 없는 주소를 요청한 것이라 다시 이어도 또 거부된다. 잇는 중의 거부는 토큰을 못 받았거나
      // 그사이 다른 탭의 로그인으로 바뀐 것이라, 토큰을 새로 읽어 다시 이으면 풀린다.
      if (client.connected && headers.message === "FORBIDDEN") {
        void client.deactivate();
      }
    },
  });
  client.activate();

  return {
    /** 이어져 있지 않으면 보내지 않고 false를 준다. true여도 서버에 닿았는지는 알 수 없다. */
    send: (path: string, body: object) => {
      if (!client.connected) return false;
      client.publish({
        destination: `/pub/broadcasts/${broadcastId}/${path}`,
        body: JSON.stringify(body),
        headers: { "content-type": "application/json" },
      });
      return true;
    },
    close: () => {
      closed = true;
      void client.deactivate();
    },
  };
}
