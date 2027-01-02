import type { AiStep } from "./aiBroadcasts";
import type { ModelReaction } from "../products/modelReaction";
import type { HostScene } from "./hostLines";
import { get, post, remove } from "./client";
import type { OptionOnSale } from "./products";

export type BroadcastStatus = "SCHEDULED" | "LIVE" | "ENDED";

/** TIME_LIMIT은 최대 방송 시간이 지나 서버가 끝낸 것이다. */
export type EndReason = "HOST" | "OPERATOR" | "TIME_LIMIT";

export type Broadcast = {
  aiHosted: boolean;
  id: number;
  title: string;
  status: BroadcastStatus;
  /** 상품을 파는 기업. */
  companyNickname: string;
  companyId?: number | null;
  hostId?: number | null;
  hostNickname?: string | null;
  startedAt: string | null;
  /** 저절로 끝날 때. 방송 중이 아니거나 시간 제한이 없으면 null. */
  endsAt: string | null;
  /** 끝나지 않았으면 null. */
  endReason: EndReason | null;
  /** 지금 틀 영상의 주소. 방송 중이 아니거나 영상이 없으면 null. */
  playbackUrl: string | null;
  /** 녹화하는 방송인가. 그래야 지난 설명 장면을 볼 수 있다. */
  recorded: boolean;
  /** 서버와 운영자가 모두 음성 감지를 켰는가. */
  speechToText: boolean;
  sound: Sound;
  /** AI 진행자가 지금 하는 말. 사람이 진행하는 방송이면 null. */
  host: HostScene | null;
  /** 올린 공지가 없으면 null. */
  notice: BroadcastNotice | null;
  /** 아직 소개한 상품이 없으면 null. */
  current: CurrentProduct | null;
  /** 소개할 순서대로 온다. */
  products: BroadcastProduct[];
};

/** 위험한 말이 나와 소리가 꺼져 있는지. version은 클수록 새것이고, note는 바로잡아 켜졌다는 소식에만 있다. */
export type Sound = { off: boolean; version: number; note: string | null };

/** 풀리지 않은 위험한 말 하나. 쇼호스트에게만 온다. */
export type SpeechWarning = {
  id: number;
  kind: "PROFANITY";
  word: string;
  reason: string;
  advice: string;
  spokenAt: string;
};

/** ENDED는 방송이 끝나며 풀린 것이다. */
export type ReleasedBy = "CORRECTED" | "HOST" | "LOST" | "ENDED";

/** version은 클수록 새것이다. released는 모두 풀려 소리가 켜졌다는 소식에만 있다. */
export type SpeechWarnings = {
  version: number;
  open: SpeechWarning[];
  released: ReleasedBy | null;
};

/** 채팅 맨 위에 붙는 공지. postedAt은 나중에 올린 것일수록 늦다. */
export type BroadcastNotice = { body: string; postedAt: string };

/**
 * 마지막으로 소개한 상품. eventId는 나중에 바뀐 것일수록 크고, offsetMs는 소개를 시작한 방송 시각이다. endedMs는 설명을
 * 끝낸 방송 시각이고, 지금 소개하는 중이면 null이다.
 */
export type CurrentProduct = {
  productId: number;
  eventId: number;
  offsetMs: number;
  endedMs: number | null;
};

/** 소재, 관리 방법, 사이즈표는 기업이 적지 않았으면 null. */
export type BroadcastProduct = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  material: string | null;
  care: string | null;
  sizeGuide: string | null;
  /** 한 번이라도 소개했는지. */
  introduced: boolean;
  options: OptionOnSale[];
};

/**
 * 방송 중인 방송 하나. product는 마지막으로 소개한 상품이고, 담은 상품이 없으면 null. categories와 kindIds는 담은 상품
 * 모두의 카테고리와 종류다.
 */
export type LiveBroadcast = {
  id: number;
  title: string;
  hostNickname: string;
  startedAt: string;
  product: { name: string; imageUrl: string; price: number } | null;
  categories: string[];
  kindIds: number[];
};

export const fetchLiveBroadcasts = () => get<LiveBroadcast[]>("/broadcasts");

export type ReplayManagement = "NONE" | "DELETABLE" | "DELETED";

export const deleteReplay = (id: number) =>
  remove<void>(`/broadcasts/${id}/replay`);

/** 내가 맡은 방송 하나. 쇼호스트는 진행하는 방송, 기업은 자기가 만든 방송이다. */
export type MyBroadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  /** 켜고 끄는 사람. 기업이 직접 켜는 방송이면 그 기업이다. */
  hostId: number;
  startedAt: string | null;
  endedAt: string | null;
  endReason: EndReason | null;
  /** 운영자가 끝내며 적은 이유. 운영자가 끝낸 방송이 아니면 null. */
  endNote: string | null;
  /** AI에게 맡긴 방송이 아니면 null. startsAt은 승인하면 저절로 켜지는 때다. */
  ai: { step: AiStep; startsAt: string } | null;
  replay: ReplayManagement;
  replayAvailable: boolean;
  /** 기업이 남긴 별점 1~5. 평가가 없으면 null. */
  stars: number | null;
};

export const fetchMyBroadcasts = () => get<MyBroadcast[]>("/broadcasts/mine");

/** 끝난 방송의 평가. 맡긴 기업과 진행한 쇼호스트만 읽는다. */
export type BroadcastReview = {
  /** 읽는 사람이 지금 평가를 남길 수 있다. */
  canReview: boolean;
  review: { stars: number; message: string | null; reviewedAt: string } | null;
};

export const fetchReview = (id: number) =>
  get<BroadcastReview>(`/broadcasts/${id}/review`);

/** 평가를 남긴다. 고칠 수 없다. 같은 평가를 다시 보내면 처음의 답이 온다. */
export const reviewBroadcast = (id: number, stars: number, message: string) =>
  post<BroadcastReview>(`/broadcasts/${id}/review`, { stars, message });

/** 방송을 맡길 수 있는 쇼호스트. */
export type Host = { id: number; nickname: string };

export const fetchHosts = () => get<Host[]>("/broadcasts/hosts");

/** hostId가 자기 번호이면 기업이 직접 켠다. productIds의 순서가 소개할 순서다. */
export const bookBroadcast = (booking: {
  aiHosted?: boolean;
  title: string;
  hostId: number;
  productIds: number[];
}) => post<MyBroadcast>("/broadcasts", booking);

/**
 * 영상을 보낼 곳과 열쇠. 영상을 보내지 않는 서버이면 null. 열쇠를 아는 사람은 누구나 이 방송에 영상을 보낼 수
 * 있으므로 화면이나 로그에 남기지 않는다.
 */
export const openIngest = (id: number) =>
  post<{ endpoint: string; streamKey: string } | null>(
    `/broadcasts/${id}/ingest`,
  );

/**
 * 이 방송의 소리를 AI 엔진에 보낼 때 내는 표. 감지가 꺼져 있으면 null. 표를 아는 사람은 누구나 이 방송인 척
 * 말할 수 있으므로 화면이나 로그에 남기지 않는다.
 */
export const openSpeech = (id: number) =>
  post<{ ticket: string } | null>(`/broadcasts/${id}/speech-ticket`);

/** 어느 창에서든 이 방송의 말을 듣고 있는가. */
export const fetchSpeechListening = (id: number) =>
  get<{ listening: boolean; speechToText: boolean; revision: number }>(
    `/broadcasts/${id}/speech-listening`,
  );

export const fetchSpeechWarnings = (id: number) =>
  get<SpeechWarnings>(`/broadcasts/${id}/speech-warnings`);

/** 소리를 다시 켠다. lost는 말을 들을 수 없어 화면이 저절로 푸는 것이다. 이미 풀린 것이면 지금 상태만 온다. */
export const releaseSpeechWarnings = (
  id: number,
  release: { ids: number[]; lost: boolean },
) => post<SpeechWarnings>(`/broadcasts/${id}/speech-warnings/release`, release);

export const startBroadcast = (id: number) =>
  post<{ status: BroadcastStatus; startedAt: string }>(
    `/broadcasts/${id}/start`,
  );

/** 소개하는 상품을 바꾼다. 이미 소개하는 상품이면 처음 소개를 시작한 때가 그대로 온다. */
export const introduceProduct = (
  id: number,
  productId: number,
  eventId?: number,
) =>
  post<CurrentProduct>(`/broadcasts/${id}/current-product`, {
    productId,
    eventId,
  });

/** 다음 상품으로 넘기지 않고 설명을 끝낸다. 이미 끝냈으면 처음 끝낸 때가 그대로 온다. */
export const finishProduct = (id: number, eventId?: number) =>
  post<CurrentProduct>(`/broadcasts/${id}/current-product/end`, { eventId });

/** 공지를 올린다. 앞의 공지는 내려간다. */
export const postNotice = (id: number, body: string) =>
  post<BroadcastNotice>(`/broadcasts/${id}/notice`, { body });

/** 상품의 지난 설명 장면. url은 재생 목록의 주소이고, offsetMs는 소개를 시작한 방송 시각이다. */
export type Scene = { productId: number; offsetMs: number; url: string };

export const fetchScene = (id: number, productId: number, atMs?: number) =>
  get<Scene>(
    `/broadcasts/${id}/scenes/${productId}${atMs === undefined ? "" : "?atMs=" + atMs}`,
  );

export type FullReplay = { url: string; durationMs: number };
export type Playback = Scene | { productId: null; url: string };

export type Timeline = {
  replay: FullReplay | null;
  availability: "NONE" | "PREPARING" | "READY";
  marks: { productId: number; topic: string; offsetMs: number }[];
};

export const fetchTimeline = (id: number) =>
  get<Timeline>(`/broadcasts/${id}/timeline`);

export const endBroadcast = (id: number) =>
  post<{ status: BroadcastStatus; endedAt: string; endReason: EndReason }>(
    `/broadcasts/${id}/end`,
  );

export const fetchBroadcast = (id: number) =>
  get<Broadcast>(`/broadcasts/${id}`);

export type LiveMetrics = {
  viewerCount: number;
  likeCount: number;
  orderCount: number;
  salesAmount: number;
};

export const fetchLiveMetrics = (id: number) =>
  get<LiveMetrics>(`/broadcasts/${id}/live-metrics`);

type ComparisonRow = {
  name: string;
  broadcastCount: number;
  averageOrders: number;
  averageSales: number;
};

export type HostComparison = ComparisonRow & {
  selfHosted: boolean;
  recordedCount: number;
  averageVisitors: number | null;
};

export type ProductComparison = ComparisonRow & {
  productId: number;
  averageQuantity: number;
};

export const fetchBroadcastComparison = () =>
  get<{ hosts: HostComparison[]; products: ProductComparison[] }>(
    "/broadcasts/comparison",
  );

export type ReportEntry = { offsetMs: number } & (
  | { type: "STARTED" | "ENTERED" | "CHAT_BLOCKED" | "ENDED" }
  | { type: "PRODUCT_CHANGED"; productName: string | null }
  | { type: "PURCHASED"; productName: string | null; amount: number }
);

export type ReportReaction = { visitorCount: number; totalCount: number };

export type BroadcastReport = {
  visitorCount: number | null;
  trend: { count: number; offsetMs: number }[];
  averageWatchMs: number | null;
  durationMs: number;
  chatCount: number;
  productClicks: ReportReaction | null;
  sceneViews: ReportReaction | null;
  products: {
    name: string;
    introducedMs: number | null;
    newVisitorCount: number | null;
    clickerCount: number | null;
    sceneViewerCount: number | null;
    buyerCount: number;
    orderCount: number;
    salesAmount: number;
  }[];
  peak: { count: number; offsetMs: number } | null;
  orderCount: number;
  salesAmount: number;
  endReason: EndReason;
  timeline: ReportEntry[];
};

export const fetchReplayPoint = (
  id: number,
  atMs: number,
  signal: AbortSignal,
) =>
  get<{ url: string; positionMs: number }>(
    `/broadcasts/${id}/scenes/full?atMs=${atMs}`,
    signal,
  );

export const fetchBroadcastReport = (id: number) =>
  get<BroadcastReport>(`/broadcasts/${id}/report`);

export type Click = {
  clickId: string;
  visitorId: string;
  type: "PRODUCT_CLICKED" | "SCENE_VIEWED" | ModelReaction;
  productId: number;
};

/** 누르고 곧바로 로그인이나 결제로 화면을 떠나도 가도록 keepalive로 보낸다. */
export const recordClick = (id: number, click: Click) =>
  post<null>(`/broadcasts/${id}/clicks`, click, {}, { keepalive: true });

export function signalViewing(
  id: number,
  visitorId: string,
  playbackId: string,
  watching: boolean,
) {
  return post<null>(
    `/broadcasts/${id}/entries`,
    { visitorId, playbackId, watching },
    {},
    { keepalive: !watching },
  );
}
