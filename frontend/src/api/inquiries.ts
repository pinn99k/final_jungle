import { tokenOf, fetchMe } from "./auth";
import {
  ApiError,
  csrfHeader,
  get,
  post,
  postAudio,
  put,
  remove,
  readCsrfCookie,
} from "./client";
import { readMyOrdersWithGuard } from "../order/myOrdersGuard";
import { readInSameSession } from "../notification/sameSession";

export type Inquiry = {
  hidden: false;
  source: "PRODUCT" | "LIVE_CHAT" | "LIVE_AI";
  broadcastId: number | null;
  id: number;
  productId: number;
  productName: string;
  optionId: number | null;
  color: string | null;
  size: string | null;
  isPublic: boolean;
  question: string;
  answer: string | null;
  createdAt: string;
  answeredAt: string | null;
};
export type BoardRow = Inquiry | { hidden: true };
export type OfficialQa = {
  id: number;
  question: string;
  answer: string;
  updatedAt: string;
  revision: number;
};
export const officialQas = (productId: number, signal: AbortSignal) =>
  get<OfficialQa[]>("/products/" + productId + "/qas", signal);

type Approved = { question: string; answer: string; confirmed: boolean };
export async function publishQa(
  seller: number,
  inquiry: number,
  body: Approved,
) {
  return post<OfficialQa>(
    "/seller/inquiries/" + inquiry + "/qa",
    body,
    await tokenOf(seller),
  );
}
const qaPath = (productId: number, id: number) =>
  "/seller/products/" + productId + "/qas/" + id;
export async function editQa(
  seller: number,
  productId: number,
  qa: OfficialQa,
  body: Approved,
) {
  return put<OfficialQa>(
    qaPath(productId, qa.id),
    { ...body, revision: qa.revision },
    await tokenOf(seller),
  );
}
export async function deleteQa(
  seller: number,
  productId: number,
  qa: OfficialQa,
) {
  return remove<null>(
    qaPath(productId, qa.id) + "?revision=" + qa.revision,
    await tokenOf(seller),
  );
}
type InquiryPage = { items: BoardRow[]; nextCursor: number | null };
export function voiceAvailable(
  seller: number,
  inquiry: number,
  token: string | undefined,
  signal: AbortSignal,
) {
  const path = "/seller/inquiries/voice?inquiryId=" + inquiry;
  if (!token)
    return readInquiry<{ enabled: boolean }>(seller, path, token, signal);
  return readInSameSession(
    token,
    readCsrfCookie,
    () => get<{ enabled: boolean }>(path, signal),
    () => new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
  );
}
export async function voiceDraft(
  seller: number,
  inquiry: number,
  pcm: Blob,
  signal: AbortSignal,
) {
  const token = await tokenOf(seller);
  return readInSameSession(
    token["X-XSRF-TOKEN"],
    readCsrfCookie,
    () =>
      postAudio<{ draft: string }>(
        "/seller/inquiries/" + inquiry + "/voice",
        pcm,
        token,
        signal,
      ),
    () => new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
  );
}
export type Inbox = "mine" | "answered" | "waiting" | number;

export function readInquiry<T>(
  id: number,
  path: string,
  token: string | undefined,
  signal: AbortSignal,
) {
  // 비회원이 연 화면에 나중에 로그인한 사람의 비공개 글이 섞이지 않게 한다.
  if (!id)
    return get<T>(path, signal).then((value) => {
      if (token && readCsrfCookie() !== token)
        throw new ApiError("FORBIDDEN", "새로고침해 주세요.");
      return value;
    });
  return readMyOrdersWithGuard(
    id,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) => get<T>(path, signal),
      createError: (code, message) => new ApiError(code, message),
    },
    { expectedToken: token, signal },
  );
}

export async function listInquiries(
  scope: Inbox,
  id: number,
  token: string | undefined,
  cursor: number | null,
  signal: AbortSignal,
  broadcastId?: number,
) {
  const params = new URLSearchParams();
  if (!id) params.set("publicOnly", "true");
  if (cursor !== null) params.set("cursor", String(cursor));
  let path = "/inquiries";
  if (typeof scope === "number") path = "/products/" + scope + "/inquiries";
  else if (scope !== "mine") {
    path = "/seller/inquiries";
    params.set("answered", String(scope === "answered"));
    if (broadcastId) params.set("broadcastId", String(broadcastId));
  }
  const page = await readInquiry<InquiryPage>(
    id,
    path + (params.size ? "?" + params : ""),
    token,
    signal,
  );
  // 진행 화면에서도 조회한다. 잘못된 응답은 문의함에서만 실패로 처리해 송출을 유지한다.
  if (!Array.isArray(page?.items) || page.items.some((row) => !row)) {
    throw new ApiError("INVALID_RESPONSE", "문의 목록을 확인할 수 없어요.");
  }
  return page;
}

export async function sendInquiry(
  memberId: number,
  productId: number,
  body: {
    requestId: string;
    optionId: number | null;
    question: string;
    isPublic: boolean;
    broadcastId?: number;
  },
) {
  return post<{ id: number }>(
    "/products/" + productId + "/inquiries",
    body,
    await tokenOf(memberId),
  );
}

export async function answerInquiries(
  memberId: number,
  inquiryIds: number[],
  answer: string,
) {
  return post<null>(
    "/seller/inquiries/answers",
    { inquiryIds, answer },
    await tokenOf(memberId),
  );
}
