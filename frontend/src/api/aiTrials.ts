import type { SentEvent, TestKind } from "./aiBroadcasts";
import { get, post, remove } from "./client";

/** 켤 수 없는 까닭. 서버 설정이 빠졌거나, 오늘 쓸 돈이 모자라거나, 상품이 없다. */
export type TrialBlocked =
  | "OFF"
  | "ENGINE"
  | "WRITER"
  | "KEY"
  | "MODEL"
  | "CAP"
  | "VOICE"
  | "MONEY"
  | "PRODUCT";

export type TrialStep = "WRITING" | "VOICING" | "LIVE" | "ENDED";

/** 끝난 까닭. DONE은 5분이 됐거나 마지막 인사를 마친 것이다. */
export type TrialEnd =
  "DONE" | "STOPPED" | "SCRIPT" | "HOST" | "MONEY" | "LATE";

export type Trial = {
  id: number;
  /** 켜기 전에 끝났으면 null. */
  broadcastId: number | null;
  step: TrialStep;
  /** 방송이 끝날 때까지 남은 시간. 방송 중이 아니면 null. */
  leftMs: number | null;
  endReason: TrialEnd | null;
};

export type Trials = {
  blocked: TrialBlocked | null;
  /** 오늘 쓴 돈. 알 수 없으면 null. */
  spentUsd: number | null;
  limitUsd: number | null;
  /** 목소리가 흥얼거리는 가짜인 서버인지. */
  fakeVoice: boolean;
  products: { id: number; name: string; imageUrl: string; price: number }[];
  /** 다른 사람이 시험하고 있으면 늦어도 몇 분 뒤에 끝나는지. */
  busyMinutes: number | null;
  /** 내가 마지막으로 한 시험. 끝나고 10분이 지나면 null. */
  trial: Trial | null;
};

export const fetchTrials = () => get<Trials>("/ai-trials");

export const startTrial = (productIds: number[]) =>
  post<Trials>("/ai-trials", { productIds });

export const stopTrial = (id: number) => remove<Trials>(`/ai-trials/${id}`);

export const sendTrialEvent = (
  id: number,
  kind: TestKind,
  productId?: number,
) => post<SentEvent>(`/ai-trials/${id}/events`, { kind, productId });

/** 이 방송 안에서만 재고를 줄인다. 비워 보내면 모두 되돌린다. */
export const changeTrialStocks = (
  id: number,
  stocks: { optionId: number; stock: number }[],
) => post<void>(`/ai-trials/${id}/stocks`, { stocks });
