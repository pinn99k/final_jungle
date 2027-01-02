/** AI 진행자의 한마디. 서버의 HostLine과 같다(docs/api.md 6장 HOST_LINE). */
export type HostLine = {
  /** 말할 때마다 다르다. */
  id: string;
  text: string;
  /** 이어서 틀 소리. 비어 있으면 소리를 만들지 못한 말이라 자막만 나온다. */
  sounds: { url: string; ms: number }[];
  /** 받은 때부터 이만큼(ms) 뒤에 시작한다. 이미 시작한 말이면 음수다. */
  startsInMs: number;
  durationMs: number;
  /** 말하는 동안의 표정. atMs는 말을 시작한 때부터 센다. */
  faces: { atMs: number; emotion: Emotion }[];
  /** 목소리와 몸짓의 기운. 평소가 1이고 속상한 이야기를 들으면 내려간다. */
  energy: number;
  gesture: "idle" | "greet" | "show" | "nod" | "think" | "bow";
  productId: number | null;
  replyTo: { nickname: string; text: string } | null;
};

export type Emotion = "neutral" | "relaxed" | "happy" | "surprised" | "sad";

/** 진행자가 하던 말을 끊었다(docs/api.md 6장 HOST_CUT). */
export type HostCut = {
  lineId: string;
  /** 그 말을 시작한 때부터 이만큼 지난 곳에서 소리, 입, 자막을 함께 멈춘다. */
  stopAfterMs: number;
};

/** AI가 채팅에 한 답. 같은 id로 다시 오면 길어진 글이다(docs/api.md 6장 HOST_REPLY). */
export type HostReply = {
  id: string;
  /** 이 번호의 글 바로 뒤에 놓는다. */
  after: number;
  nicknames: string[];
  body: string;
  /** 말로 답한 진행자(HOST)이거나 글로만 답한 관리봇(MANAGER)이다. */
  by: "HOST" | "MANAGER";
};

/** 방송에 막 들어온 화면이 읽는 것. */
export type HostScene = {
  /** 지금 하는 말. 쉬는 중이면 null. */
  line: HostLine | null;
  /** 미리 받아 둘 소리의 주소. */
  sounds: string[];
  replies: HostReply[];
};
