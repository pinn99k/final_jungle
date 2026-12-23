import type { BroadcastRequest } from "./requests";
import { sampleProducts } from "./sampleShop";

const pick = (...ids: number[]) =>
  sampleProducts.filter((product) => ids.includes(product.id));

const guide =
  "재생, 치료, 회복처럼 의약품으로 들리는 말은 쓰지 않아요. 광고 표시와 사용감의 개인차를 방송에서 알려 주세요.";

const hayun = { host: "하윤", intro: "화장품 방송을 2년째 하고 있어요." };
const jungmin = { host: "정민", intro: "보습 제품을 주로 소개해 왔어요." };
const seoa = { host: "서아", intro: "색조와 클렌징 방송 경험이 있어요." };
const doyun = { host: "도윤", intro: "성분을 쉽게 풀어 설명해요." };

export const sampleRequests: BroadcastRequest[] = [
  {
    id: 1,
    title: "수분 토너 한정 딜 라이브",
    company: "모아결",
    startsAt: "2027-01-09T19:00:00+09:00",
    minutes: 60,
    products: pick(101, 105),
    pay: "40만원",
    deadline: "2027-01-05T23:59:00+09:00",
    guide,
    applicants: [jungmin, seoa],
  },
  {
    id: 2,
    title: "판테놀 앰플 신제품 소개",
    company: "온새결",
    startsAt: "2027-01-12T20:00:00+09:00",
    minutes: 45,
    products: pick(102, 106),
    pay: "30만원",
    deadline: "2027-01-08T23:59:00+09:00",
    guide,
    applicants: [doyun],
  },
  {
    id: 3,
    title: "클렌징 루틴 라이브",
    company: "도톰결",
    startsAt: "2027-01-14T21:00:00+09:00",
    minutes: 60,
    products: pick(108, 112),
    pay: "35만원",
    deadline: "2027-01-10T23:59:00+09:00",
    guide,
    applicants: [hayun, seoa],
  },
  {
    // 4번과 시간이 겹쳐 하윤을 선정할 수 없는 예시
    id: 5,
    title: "클렌징 워터 연말 특집",
    company: "모아결",
    startsAt: "2026-12-30T19:30:00+09:00",
    minutes: 45,
    products: pick(109),
    pay: "30만원",
    deadline: "2026-12-29T23:59:00+09:00",
    guide,
    applicants: [hayun, doyun],
  },
  {
    id: 4,
    title: "세안 뒤 3분, 토너와 세럼 순서",
    company: "모아결",
    startsAt: "2026-12-30T19:00:00+09:00",
    minutes: 60,
    products: pick(101, 102, 105),
    pay: "40만원",
    deadline: "2026-12-27T23:59:00+09:00",
    guide,
    applicants: [hayun, jungmin],
    confirmed: { host: "하윤", broadcastId: 46 },
  },
];
