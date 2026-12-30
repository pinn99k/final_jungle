import { deskProducts, deskVideo } from "./deskBroadcast.ts";
import { demoProducts, type DemoProduct, sceneAt } from "./demoTimeline.ts";

export type DemoChannel = {
  id: "desk" | "set" | "soap" | "toothpaste";
  /** 채널마다 회차를 다른 시각에 시작하기 위한 초 단위 차이. */
  offset: number;
  name: string;
  headline: string;
  product: DemoProduct;
  /** 원본에서 이 상품을 소개하는 구간. 초 단위로 시작은 포함하고 끝은 제외한다. */
  spans: readonly (readonly [number, number])[];
  /** 따로 찍은 가로 방송. 없으면 시연 녹화본에서 위의 구간만 튼다. */
  own?: typeof deskVideo;
};

export const demoChannels: DemoChannel[] = [
  {
    id: "desk",
    offset: 0,
    name: "책상 용품",
    headline: "매일 쓰는 책상 용품",
    product: deskProducts[0],
    spans: [[0, deskVideo.duration]],
    own: deskVideo,
  },
  {
    id: "set",
    offset: 0,
    name: "생활세트",
    headline: "비누와 치약을 한 상자에",
    product: demoProducts[0],
    spans: [
      [12, 72],
      [400, 434],
      [957, 1043],
    ],
  },
  {
    id: "soap",
    offset: 37,
    name: "비누",
    headline: "향부터 거품까지 직접 시연",
    product: demoProducts[1],
    spans: [
      [92, 392],
      [441, 681],
    ],
  },
  {
    id: "toothpaste",
    offset: 83,
    name: "치약",
    headline: "성분과 제형을 가까이서",
    product: demoProducts[2],
    spans: [[707, 947]],
  },
];

/** 녹화본에서 가져온 장면을 표지와 미리보기 양쪽에 쓴다. */
export const demoStill = (channel: DemoChannel) =>
  channel.own?.still ?? channel.product.image;

export const previewVideo = (channel: DemoChannel) =>
  `/demo/${channel.id}-preview.mp4`;

/** 지금 소개하는 상품과 주제. 한 방송에서 여러 상품을 팔면 시각에 따라 바뀐다. */
export function introducing(channel: DemoChannel, seconds: number) {
  const chapter = channel.own?.chapters.findLast(({ at }) => at <= seconds);
  if (chapter) return chapter;
  const topic = channel.own ? undefined : sceneAt(seconds)?.topic;
  return { product: channel.product, topic: topic ?? channel.name };
}

/** 입장 시각에 상관없이 같은 시계에서는 같은 장면이 나온다. 녹화본의 다른 상품 구간은 건너뛴다. */
export function onAirAt(channel: DemoChannel, nowMs: number) {
  const duration = channel.spans.reduce(
    (sum, [from, to]) => sum + to - from,
    0,
  );
  const elapsed = ((nowMs + channel.offset * 1000) % (duration * 1000)) / 1000;
  let remaining = elapsed;
  for (const [from, to] of channel.spans) {
    if (remaining < to - from) {
      return { elapsed, time: from + remaining, from, to };
    }
    remaining -= to - from;
  }
  throw new Error("모의 방송의 재생 구간이 비어 있어요.");
}
