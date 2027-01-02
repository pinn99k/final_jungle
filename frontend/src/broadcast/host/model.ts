// 그림 조각의 자리와 움직이는 정도. 그림을 바꾸면 이 파일과 art 폴더만 바꾼다.
// 자리는 모두 원래 그림(1408x1664)의 픽셀이다.
import back from "./art/back.webp";
import body from "./art/body.webp";
import face from "./art/face.webp";
import hair from "./art/hair.webp";
import parts from "./art/parts.webp";
import wave from "./art/wave.webp";
import palm from "./art/palm.webp";
import point from "./art/point.webp";
import type { Hand } from "./puppet";

type Box = readonly [x: number, y: number, width: number, height: number];
export type Point = readonly [x: number, y: number];
export type Layer = { src: string; box: Box } & (
  | { kind: "head"; dome: number; depth: number; loose: 0 | 1 | 2 }
  | { kind: "body" }
  | { kind: "hand"; hand: Hand; elbow: Point; away: number }
);
export type Eye = {
  up: Point[];
  low: Point[];
  shut: Point[];
  grin: Point[];
  iris: readonly [x: number, y: number, rx: number, ry: number];
};
/** 조각 그림에서의 자리(앞 넷)와 원래 그림에서의 자리(뒤 둘) */
type Part = readonly [number, number, number, number, number, number];

const layers: Record<string, Layer> = {
  back: {
    src: back,
    box: [353, 213, 695, 914],
    kind: "head",
    dome: 0,
    depth: -0.35,
    loose: 0,
  },
  body: { src: body, box: [0, 794, 1408, 870], kind: "body" },
  face: {
    src: face,
    box: [408, 174, 599, 817],
    kind: "head",
    dome: 0.5,
    depth: 0,
    loose: 0,
  },
  hair: {
    src: hair,
    box: [208, 27, 1010, 1423],
    kind: "head",
    dome: 0.5,
    depth: 0.09,
    loose: 1,
  },
  wave: {
    src: wave,
    box: [74, 842, 414, 1061],
    kind: "hand",
    hand: "wave",
    elbow: [350, 2010],
    away: -0.85,
  },
  palm: {
    src: palm,
    box: [140, 1101, 508, 686],
    kind: "hand",
    hand: "palm",
    elbow: [560, 1960],
    away: 0.75,
  },
  point: {
    src: point,
    box: [769, 1075, 513, 750],
    kind: "hand",
    hand: "point",
    elbow: [830, 1960],
    away: -0.75,
  },
};

export const model = {
  size: [1408, 1664] as Point,
  /** 칸이 어떤 모양이어도 꼭 보여야 하는 곳 */
  frame: [170, 0, 1068, 1664] as const,
  layers,
  order: [
    "back",
    "body",
    "face",
    "hair",
    "eyesAndMouth",
    "wave",
    "palm",
    "point",
  ],
  head: {
    centre: [708, 600] as Point,
    radius: [400, 480] as Point,
    pivot: [708, 1040] as Point,
    dome: 0.5,
  },
  /** 목이 고개를 따라 움직이는 높이, 숨 쉴 때 움직이는 높이 */
  neck: [960, 1160, 1250, 1664] as const,
  /** 머리카락이 이 높이부터 아래로 갈수록 더 흔들린다 */
  hairY: [640, 1500] as Point,
  parts,
  face: { box: [400, 430, 620, 480] as Box },
  part: {
    lash_left: [0, 0, 209, 113, 416, 505] as Part,
    lash_right: [211, 0, 217, 112, 777, 506] as Part,
    iris_right: [0, 115, 97, 104, 813, 552] as Part,
    iris_left: [99, 115, 95, 103, 507, 554] as Part,
    low_left: [196, 115, 204, 63, 416, 602] as Part,
    low_right: [0, 221, 208, 61, 786, 601] as Part,
  },
  eyes: {
    left: {
      up: [
        [466.7, 603.3],
        [471.7, 590.0],
        [483.3, 578.3],
        [506.7, 566.0],
        [533.3, 562.0],
        [556.7, 561.0],
        [580.0, 565.0],
        [600.0, 576.7],
        [618.3, 598.3],
      ],
      low: [
        [466.7, 603.3],
        [478.3, 626.7],
        [496.7, 640.7],
        [516.7, 647.3],
        [546.7, 650.0],
        [580.0, 648.7],
        [603.3, 643.3],
        [615.0, 626.7],
        [618.3, 598.3],
      ],
      shut: [
        [466.7, 612.7],
        [486.7, 627.3],
        [513.3, 638.0],
        [546.7, 642.7],
        [580.0, 638.7],
        [603.3, 628.7],
        [618.3, 615.3],
      ],
      grin: [
        [466.7, 632.0],
        [486.7, 616.7],
        [513.3, 606.0],
        [546.7, 602.0],
        [580.0, 606.7],
        [603.3, 617.3],
        [618.3, 630.7],
      ],
      iris: [554.0, 605.0, 45.7, 50.0],
    } as Eye,
    right: {
      up: [
        [788.3, 598.3],
        [800.0, 581.7],
        [813.3, 572.7],
        [833.3, 563.3],
        [858.3, 560.7],
        [883.3, 562.3],
        [910.0, 571.7],
        [933.3, 588.3],
        [943.3, 603.3],
      ],
      low: [
        [788.3, 598.3],
        [792.7, 626.7],
        [805.0, 643.3],
        [833.3, 647.3],
        [866.7, 649.3],
        [900.0, 647.3],
        [920.0, 640.0],
        [935.0, 625.0],
        [943.3, 603.3],
      ],
      shut: [
        [788.3, 615.3],
        [805.0, 628.7],
        [830.0, 638.7],
        [863.3, 642.7],
        [896.7, 638.0],
        [923.3, 627.3],
        [943.3, 612.7],
      ],
      grin: [
        [788.3, 630.7],
        [805.0, 617.3],
        [830.0, 606.7],
        [863.3, 602.0],
        [896.7, 606.0],
        [923.3, 616.7],
        [943.3, 632.0],
      ],
      iris: [861.0, 603.3, 46.3, 50.0],
    } as Eye,
  },
  brow: {
    left: [530, 471] as Point,
    right: [890, 471] as Point,
    width: 92,
    arch: 12,
    thick: 20,
    drop: 26,
  },
  mouth: { at: [708, 832] as Point, width: 82, open: 82, curve: 15, line: 5 },
  colour: {
    white: "#ffffff",
    whiteShade: "#c3c4d2",
    lidShadow: "rgba(70,40,60,.20)",
    brow: "#6e5049",
    lipLine: "#5b2a28",
    lip: "#a4544d",
    mouth: "#8b2b35",
    tongue: "#f0898b",
    lowerLip: "rgba(244,150,140,.55)",
  },
};
