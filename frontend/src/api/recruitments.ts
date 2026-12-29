import { get, post } from "./client";

/** 쇼호스트를 모집하는 글 하나. */
export type Recruitment = {
  id: number;
  companyNickname: string;
  /** 방송할 한국 날짜. "2027-01-15" */
  broadcastOn: string;
  /** 방송 한 번의 보수. */
  pay: number;
  /** 원하는 방송 모습. */
  description: string;
  applyUntil: string;
  /** 모집 중인가. 기업이 직접 마감했거나 applyUntil이 지나면 false. */
  open: boolean;
  /** 소개할 순서대로 온다. */
  products: { id: number; name: string; imageUrl: string; price: number }[];
};

/** nextBefore는 이어서 읽을 때 보낼 번호. 더 없으면 null. */
export type RecruitmentPage = {
  recruitments: Recruitment[];
  nextBefore: number | null;
};

/** 모집 중인 글을 최근 것부터. 쇼호스트만 읽는다. */
export const fetchOpenRecruitments = (before: number | null) =>
  get<RecruitmentPage>(
    `/recruitments${before === null ? "" : `?before=${before}`}`,
  );

/** 기업이 올린 자기 글. 마감된 글도 온다. */
export const fetchMyRecruitments = () =>
  get<Recruitment[]>("/recruitments/mine");

export const fetchRecruitment = (id: number) =>
  get<Recruitment>(`/recruitments/${id}`);

export type NewRecruitment = Pick<
  Recruitment,
  "broadcastOn" | "pay" | "description" | "applyUntil"
> & { productIds: number[] };

/** 같은 requestId로 다시 보내면 새로 올리지 않고 처음의 답이 온다. */
export const postRecruitment = (requestId: string, written: NewRecruitment) =>
  post<Recruitment>("/recruitments", written, { "Idempotency-Key": requestId });

/** 모집을 마감한다. 되돌릴 수 없다. */
export const closeRecruitment = (id: number) =>
  post<Recruitment>(`/recruitments/${id}/close`);
