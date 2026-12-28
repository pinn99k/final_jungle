/** Tailwind가 찾을 수 있게 이름을 통째로 적는다. */
const TILES = [
  "bg-tile-peach",
  "bg-tile-aqua",
  "bg-tile-rose",
  "bg-tile-lemon",
  "bg-tile-pink",
];

/** 방송의 바탕색. 목록이 바뀌거나 크게 띄워도 같은 방송은 같은 색이다. */
export const tileOf = (broadcastId: number) =>
  TILES[(broadcastId - 1) % TILES.length];
