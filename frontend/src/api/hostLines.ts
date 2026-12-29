/** AI 진행자의 한마디. 서버의 HostLine과 같다(docs/api.md 6장 HOST_LINE). */
export type HostLine = {
  /** 말할 때마다 다르다. */
  id: string;
  text: string;
  /** 미리 만든 소리. 없으면 null이고 브라우저가 읽는다. */
  audioUrl: string | null;
  /** 말을 시작한 시각(ms). */
  startedAt: number;
  durationMs: number;
  emotion: "neutral" | "relaxed" | "happy" | "surprised" | "sad";
  gesture: "idle" | "greet" | "show" | "nod" | "think" | "bow";
  productId: number | null;
  replyTo: { nickname: string; text: string } | null;
};

/** AI 진행자가 채팅에 한 답. 채팅 사이에 놓는다. */
export type HostReply = {
  /** 답한 말(HostLine)의 번호. */
  id: string;
  /** 이 번호의 글 바로 뒤에 놓는다. */
  after: number;
  nickname: string;
  body: string;
};

/** 진행자가 손님의 글을 알아챘다. 말로 하는 답은 곧 HostLine으로 온다(docs/api.md 6장 HOST_NOTICED). */
export type HostNotice = {
  nickname: string;
  text: string;
  /** 알아챌 때 하고 있던 말. */
  lineId: string | null;
  /** 하던 말을 끊을 곳(그 말을 시작한 때부터 ms). 끝까지 말하면 null이다. */
  stopAfterMs: number | null;
};
