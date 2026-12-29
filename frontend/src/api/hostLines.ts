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
