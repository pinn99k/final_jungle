import { fetchMe } from "./auth";
import { ApiError, csrfHeader, get, post } from "./client";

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
  /** 읽는 쇼호스트의 지원. 지원하지 않았거나 기업이 읽으면 null. */
  application: { message: string | null; appliedAt: string } | null;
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

/** 쇼호스트가 지원한 글을 최근에 지원한 것부터. 마감된 글도 온다. */
export const fetchAppliedRecruitments = () =>
  get<Recruitment[]>("/recruitments/applied");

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

/**
 * showhostId로 로그인해 있을 때만 지원한다. 취소할 수 없다. 같은 한마디로 다시 보내면 처음의 답이 온다.
 */
export async function applyTo(showhostId: number, id: number, message: string) {
  // 다른 탭에서 계정이 바뀌면 서버는 바뀐 사람의 지원으로 받는다. 주문(orders.ts)처럼 토큰을 먼저 받고 누구인지 물어,
  // 물은 뒤에 바뀌어도 옛 토큰이라 걸리게 한다.
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me === null) throw new ApiError("UNAUTHORIZED", "로그인이 풀렸어요.");
  if (me.id !== showhostId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return post<Recruitment>(
    `/recruitments/${id}/applications`,
    { message },
    token,
  );
}

/** 모집 글에 지원한 쇼호스트. */
export type Applicant = {
  showhostId: number;
  nickname: string;
  message: string | null;
  appliedAt: string;
};

/** 먼저 지원한 사람부터. 글을 올린 기업만 읽는다. */
export const fetchApplicants = (id: number) =>
  get<Applicant[]>(`/recruitments/${id}/applications`);

/** 모집을 마감한다. 되돌릴 수 없다. */
export const closeRecruitment = (id: number) =>
  post<Recruitment>(`/recruitments/${id}/close`);
