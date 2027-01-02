import { fetchMe, tokenOf } from "./auth";
import { ApiError, csrfHeader, get, post, readCsrfCookie } from "./client";
import { readMyOrdersWithGuard } from "../order/myOrdersGuard";

export type InquiryAccess = { memberId: number; session?: string };
export type InquiryTarget = InquiryAccess & {
  orderId: number;
  companyId: number;
};
type Status = "WAITING" | "ANSWERED" | "CLOSED";
export type Conversation = {
  status: "NEW" | Status;
  messages: {
    id: number;
    inquiryId: number;
    author: "BUYER" | "COMPANY";
    body: string;
    createdAt: string;
  }[];
};
type Inbox = {
  entries: {
    orderId: number;
    productName: string;
    status: Status;
    updatedAt: string;
  }[];
  nextBefore: number | null;
};

const path = ({ orderId, companyId }: InquiryTarget) =>
  `/orders/${orderId}/inquiries/${companyId}`;

function read<T>(
  { memberId, session }: InquiryAccess,
  url: string,
  signal: AbortSignal,
) {
  return readMyOrdersWithGuard(
    memberId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (s) => get<T>(url, s),
      createError: (code, message) => new ApiError(code, message),
    },
    { expectedToken: session, signal },
  );
}

export const fetchInquiries = (
  access: InquiryAccess,
  before: number | null,
  signal: AbortSignal,
) =>
  read<Inbox>(
    access,
    "/seller/order-inquiries" + (before === null ? "" : "?before=" + before),
    signal,
  );

export const fetchConversation = (target: InquiryTarget, signal: AbortSignal) =>
  read<Conversation>(target, path(target), signal);

export async function writeInquiry(
  target: InquiryTarget,
  current: Conversation,
  body: string,
) {
  const token = await tokenOf(target.memberId);
  if (target.session && target.session !== token["X-XSRF-TOKEN"])
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  return post<null>(
    path(target),
    {
      body: body.trim(),
      lastMessageId: current.messages.at(-1)?.id ?? 0,
      startNew: current.status === "NEW" || current.status === "CLOSED",
    },
    token,
  );
}
