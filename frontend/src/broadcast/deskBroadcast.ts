import type { DemoProduct } from "./demoTimeline.ts";

const seller = "살구상점05";

/** 배포 서버의 상품 1002, 1003, 1004와 이름, 값, 사진이 같다. */
export const deskProducts: DemoProduct[] = [
  {
    name: "87키 저소음 무선 키보드 화이트 그린",
    price: 24900,
    image: "/demo/desk-keyboard.jpg",
    seller,
  },
  {
    name: "무선 마우스 연보라",
    price: 9900,
    image: "/demo/desk-mouse.jpg",
    seller,
  },
  {
    name: "키보드 손목받침 회녹색",
    price: 12900,
    image: "/demo/desk-wrist-rest.jpg",
    seller,
  },
];

const [keyboard, mouse, wristRest] = deskProducts;

/** 12월 30일 발표에서 라이브 예시로 트는 87초짜리 녹화. 시각은 상품을 소개하기 시작하는 초다. */
export const deskVideo = {
  src: "/demo/desk.mp4",
  /** 예고편이 나오기 전에 보이는 첫 장면. */
  still: "/demo/desk-preview.jpg",
  duration: 87,
  chapters: [
    { at: 0, product: keyboard, topic: "키보드" },
    { at: 36.2, product: mouse, topic: "마우스" },
    { at: 54.2, product: wristRest, topic: "손목받침" },
  ],
};
