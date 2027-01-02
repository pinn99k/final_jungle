import {
  fetchInquiries,
  fetchConversation,
  type InquiryAccess,
  type InquiryTarget,
} from "./orderInquiries";
import { fetchProfile, fetchReplays, type PublicProfile } from "./showcase";
import { readTimelineKey, readTimelineSettings } from "./timeline";
import {
  infiniteQueryOptions,
  QueryClient,
  queryOptions,
  skipToken,
} from "@tanstack/react-query";
import {
  fetchSpeechSettings,
  fetchEndedBroadcasts,
  type EndedFilters,
  type EndedPage,
  fetchWarningRecords,
} from "./admin";
import { fetchIntroduction, findShowhosts, fetchShowhost } from "./showhosts";
import { fetchAiAvailability, fetchAiBroadcast } from "./aiBroadcasts";
import {
  fetchBroadcast,
  fetchTimeline,
  fetchBroadcastComparison,
  fetchBroadcastReport,
  fetchReplayPoint,
  fetchHosts,
  fetchLiveBroadcasts,
  fetchLiveMetrics,
  fetchMyBroadcasts,
  fetchReview,
  fetchSpeechListening,
  fetchSpeechWarnings,
  type LiveBroadcast,
} from "./broadcasts";
import { fetchAddresses } from "./addresses";
import { fetchCart } from "./cart";
import { fetchWishes, fetchWishIds } from "./wishes";
import {
  type Inbox,
  type Inquiry,
  listInquiries,
  officialQas,
  readInquiry,
  voiceAvailable,
} from "./inquiries";
import { readChapters } from "./chapters";
import { clock } from "../live/clock";
import { lookAgain } from "../studio/lookAgain";
import { type ApiError, readCsrfCookie } from "./client";
import {
  fetchNotifications,
  fetchUnreadCount,
  fetchUnreadCountAgain,
} from "./notifications";
import {
  fetchMyProduct,
  fetchProductReviews,
  fetchReviewDetails,
  fetchReviewActions,
  type ReviewStatus,
  fetchSubmissions,
  fetchMyProducts,
  fetchPopularTags,
  fetchProduct,
  fetchProductChoices,
  productQaEnabled,
  fetchProductForm,
  fetchProductKinds,
  fetchProductModel,
  fetchProducts,
  type ProductFilter,
} from "./products";
import {
  fetchApplicants,
  fetchAppliedRecruitments,
  fetchMyRecruitments,
  fetchOpenRecruitments,
  fetchRecruitment,
} from "./recruitments";
import { searchBySentence } from "./search";
import { fetchLikes } from "./likes";
import { fetchOptionalInfo } from "./optionalInfo";
import { fetchMyOrders } from "./orders";
import { fetchSellerOrders, type SellerStatus } from "./sellerOrders";

declare module "@tanstack/react-query" {
  interface Register {
    defaultError: ApiError;
  }
}

/** 다시 물으면 될 수 있는 오류. 없는 방송이나 로그인 문제는 다시 물어도 같다. */
export const TEMPORARY = ["NETWORK", "BAD_RESPONSE", "INTERNAL_ERROR"];

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (failed, { code }) => failed < 1 && TEMPORARY.includes(code),
      // 방송 중인 화면이 저절로 다시 읽다가 바뀌지 않게 한다. 필요한 화면에서만 켠다.
      refetchOnWindowFocus: false,
      refetchOnReconnect: false,
      // 기본값은 인터넷이 끊기면 오류 없이 기다리기만 해서 "불러오는 중"에 멈춘다.
      networkMode: "always",
    },
  },
});

export const productQaQuery = queryOptions({
  queryKey: ["productQaEnabled"],
  queryFn: productQaEnabled,
  staleTime: 60_000,
});

export const chaptersQuery = (id: number) =>
  queryOptions({
    queryKey: ["hostChapters", id],
    queryFn: () => readChapters(id),
    gcTime: 0,
  });
export const timelineSettingsQuery = (id: number) =>
  queryOptions({
    queryKey: ["timelineSettings", id],
    queryFn: () => readTimelineSettings(id),
    gcTime: 0,
  });
export const timelineQuery = (id: number, status: string) =>
  queryOptions({
    queryKey: ["timeline", id, status],
    queryFn: () => fetchTimeline(id),
  });

export const broadcastQuery = (id: number) =>
  queryOptions({
    queryKey: ["broadcast", id],
    queryFn: async () => {
      // 요청을 보낸 뒤에 도착한 재고 소식이 뒤늦게 온 답에 덮이지 않도록 한다.
      const askedAt = performance.now();
      return { ...(await fetchBroadcast(id)), askedAt };
    },
  });

/** 권한을 잃거나 방송이 끝나면 이전 실적을 숨기고 조회도 멈춘다. */
export const metricsUnavailable = (error: ApiError | null) =>
  error !== null &&
  ["UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "INVALID_STATE"].includes(
    error.code,
  );

export const liveMetricsQuery = (id: number) =>
  queryOptions({
    queryKey: ["liveMetrics", id],
    queryFn: () => fetchLiveMetrics(id),
    gcTime: 0,
    // 요청 자체가 늦어져도 5초가 지난 수치는 이전 값이라고 알린다.
    staleTime: 5000,
    retry: false,
    refetchInterval: ({ state }) =>
      metricsUnavailable(state.error) ? false : 3000,
    refetchOnWindowFocus: ({ state }) =>
      metricsUnavailable(state.error) ? false : "always",
    refetchOnReconnect: ({ state }) =>
      metricsUnavailable(state.error) ? false : "always",
  });

export const likesQuery = (broadcastId: number) =>
  queryOptions({
    queryKey: ["likes", broadcastId],
    queryFn: async () => {
      // 언제 물은 답인지 함께 둔다. 그 뒤에 온 소식이 더 새것이다.
      const askedAt = Date.now();
      return { ...(await fetchLikes(broadcastId)), askedAt };
    },
  });

export const broadcastComparisonQuery = queryOptions({
  queryKey: ["broadcastComparison"],
  queryFn: fetchBroadcastComparison,
  gcTime: 0,
});

export const replayPointQuery = (id: number, atMs: number | null) =>
  queryOptions({
    queryKey: ["replayPoint", id, atMs],
    queryFn:
      atMs === null
        ? skipToken
        : ({ signal }) => fetchReplayPoint(id, atMs, signal),
    gcTime: 0,
    retry: false,
  });

export const broadcastReportQuery = (id: number) =>
  queryOptions({
    queryKey: ["broadcastReport", id],
    queryFn: () => fetchBroadcastReport(id),
    // 다시 열 때 서버에서 권한과 최신 주문을 확인한다.
    gcTime: 0,
  });

export const liveBroadcastsQuery = queryOptions({
  queryKey: ["liveBroadcasts"],
  queryFn: async ({ client, queryKey }) => {
    const next = await fetchLiveBroadcasts();
    const previous = client.getQueryData<LiveBroadcast[]>(queryKey);
    // 방송 목록에는 대표 상품만 온다. 방송 구성이 바뀌면 다른 상품의 방송 번호도 다시 읽는다.
    if (previous) {
      const ids = new Set(next.map(({ id }) => id));
      if (
        previous.length !== ids.size ||
        previous.some(({ id }) => !ids.has(id))
      ) {
        const lists = { queryKey: PRODUCT_LIST_KEY };
        // 변경 전 보낸 첫 요청이 늦게 도착해 새 연결을 덮지 않도록 한다.
        await client.cancelQueries(lists);
        void client.invalidateQueries(lists);
      }
    }
    return next;
  },
});

export const myBroadcastsQuery = queryOptions({
  queryKey: ["myBroadcasts"],
  queryFn: fetchMyBroadcasts,
});

/** 서버 설정이라 화면을 새로 열기 전에는 바뀌지 않는다. 답을 모르는 동안에는 맡기기를 권하지 않는다. */
export const aiAvailabilityQuery = queryOptions({
  queryKey: ["aiAvailability"],
  queryFn: fetchAiAvailability,
  staleTime: Infinity,
});

/** AI가 일하는 동안과 시작 시각에는 바뀌었는지 스스로 다시 본다. */
export const aiBroadcastQuery = (id: number) =>
  queryOptions({
    queryKey: ["aiBroadcast", id],
    queryFn: () => fetchAiBroadcast(id),
    refetchInterval: ({ state: { data } }) => lookAgain(data, Date.now()),
  });

export const endedBroadcastsKey = ["endedBroadcasts"] as const;
export const endedBroadcastsQuery = (filters: EndedFilters, page: number) =>
  queryOptions({
    queryKey: [...endedBroadcastsKey, filters, page],
    queryFn: ({ client, signal }) =>
      noticeLost(client, fetchEndedBroadcasts(filters, page, signal)),
    gcTime: 0,
  });

export const warningRecordsQuery = queryOptions({
  queryKey: ["warningRecords"],
  queryFn: fetchWarningRecords,
});

export const speechSettingsQuery = queryOptions({
  queryKey: ["speechSettings"],
  queryFn: ({ signal }) => fetchSpeechSettings(signal),
  refetchInterval: 5000,
  refetchOnWindowFocus: true,
  refetchOnReconnect: true,
  gcTime: 0,
});

export const speechListeningQuery = (id: number) =>
  queryOptions({
    queryKey: ["speechListening", id],
    queryFn: () => fetchSpeechListening(id),
  });

export const speechWarningsQuery = (id: number) =>
  queryOptions({
    queryKey: ["speechWarnings", id],
    queryFn: async () => {
      // 늦게 온 옛 답을 가려낼 수 있게, 답을 받은 때가 아니라 물은 때를 남긴다.
      const sentAt = clock();
      return { ...(await fetchSpeechWarnings(id)), sentAt };
    },
  });

export const reviewQuery = (id: number) =>
  queryOptions({
    queryKey: ["review", id],
    queryFn: () => fetchReview(id),
  });

export const hostsQuery = queryOptions({
  queryKey: ["hosts"],
  queryFn: fetchHosts,
});

/** 계정이 바뀌면 아래 둘을 버린다. 뒤에 회원과 세션을 붙여, 바뀐 계정의 것과 섞이지 않게 한다. */
export const UNREAD_COUNT_KEY = ["unreadCount"];
export const NOTIFICATIONS_KEY = ["notifications"];

type NotificationSession = {
  token: string | undefined;
  /** 이 세션이 끝난 까닭. */
  lost?: "UNAUTHORIZED" | "FORBIDDEN";
};

/**
 * 이 탭이 알림과 장바구니를 읽는 세션. 서버에 묻지 않는다. 처음 쓸 때의 토큰을 새로 고칠 때까지 함께 쓴다. 화면마다 따로 기억하면, 다른 탭에서
 * 다시 로그인한 뒤에 연 목록은 읽히는데 상단 바는 끝난 세션으로 남아 새 알림을 묻지 않는다.
 */
export const notificationSessionQuery = queryOptions({
  queryKey: ["notificationSession"],
  queryFn: (): NotificationSession => ({ token: readCsrfCookie() }),
  enabled: false,
  initialData: (): NotificationSession => ({ token: readCsrfCookie() }),
  gcTime: Infinity,
});

export const loseSession = (
  client: QueryClient,
  lost: NonNullable<NotificationSession["lost"]>,
) => {
  client.setQueryData(
    notificationSessionQuery.queryKey,
    (session) => session && { ...session, lost },
  );
  for (const queryKey of [
    PRODUCT_REVIEWS_KEY,
    endedBroadcastsKey,
    WISH_IDS_KEY,
    WISHES_KEY,
    INQUIRIES,
  ]) {
    void client.cancelQueries({ queryKey });
    client.removeQueries({ queryKey });
  }
};

/**
 * 알림이나 장바구니를 묻거나 읽음을 보내다가 로그인이 풀렸거나 계정이 바뀐 것을 알면 적어 둔다. 하나만 알아도 앞서 받은 목록과
 * 수를 함께 숨긴다. 다른 탭의 소식은 못 받을 수 있고, 서버에서 로그인이 풀린 것은 소식이 없다.
 */
export async function noticeLost<T>(client: QueryClient, work: Promise<T>) {
  try {
    return await work;
  } catch (error) {
    const { code } = error as ApiError;
    if (code === "UNAUTHORIZED" || code === "FORBIDDEN") {
      loseSession(client, code);
    }
    throw error;
  }
}

/** 로그인한 화면이 30초마다 묻는다(docs/adr.md #341). 가려진 탭에서는 멈췄다가 돌아오면 바로 묻는다. */
export const unreadCountQuery = (memberId: number, sessionToken?: string) =>
  queryOptions({
    queryKey: [...UNREAD_COUNT_KEY, memberId, sessionToken],
    queryFn: ({ client, queryKey, signal }) =>
      noticeLost(
        client,
        // 앞서 받은 수가 있으면 이 세션이 memberId의 것임을 이미 확인했다.
        sessionToken && client.getQueryData(queryKey)
          ? fetchUnreadCountAgain(sessionToken, signal)
          : fetchUnreadCount(memberId, {
              expectedToken: sessionToken,
              signal,
            }),
      ),
    refetchInterval: 30_000,
    refetchOnWindowFocus: "always",
  });

export const notificationsQuery = (memberId: number, sessionToken?: string) =>
  infiniteQueryOptions({
    queryKey: [...NOTIFICATIONS_KEY, memberId, sessionToken],
    queryFn: ({ client, pageParam, signal }) =>
      noticeLost(
        client,
        fetchNotifications(memberId, pageParam, {
          expectedToken: sessionToken,
          signal,
        }),
      ),
    initialPageParam: null as number | null,
    getNextPageParam: ({ nextBefore }) => nextBefore,
    // 열 때마다 새로 읽는다. 앞에 본 목록이 먼저 뜨면 이미 읽은 것이 새 알림으로 보인다.
    gcTime: 0,
  });

/** 글을 올리거나 마감하거나 지원하면 아래를 함께 다시 읽는다. */
export const RECRUITMENTS_KEY = ["recruitments"];

export const introductionQuery = (member: number) =>
  queryOptions({
    queryKey: ["showhosts", "me", member],
    queryFn: ({ signal }) => fetchIntroduction(signal),
    gcTime: 0,
  });

export const showhostsQuery = (company: number, name: string) =>
  queryOptions({
    queryKey: ["showhosts", company, "search", name],
    queryFn: ({ signal }) => findShowhosts(name, signal),
    gcTime: 0,
  });

export const showhostQuery = (company: number, id: number) =>
  queryOptions({
    queryKey: ["showhosts", company, "detail", id],
    queryFn: ({ signal }) => fetchShowhost(id, signal),
    gcTime: 0,
  });

export const openRecruitmentsQuery = infiniteQueryOptions({
  queryKey: [...RECRUITMENTS_KEY, "open"],
  queryFn: ({ pageParam }) => fetchOpenRecruitments(pageParam),
  initialPageParam: null as number | null,
  getNextPageParam: ({ nextBefore }) => nextBefore,
});

export const myRecruitmentsQuery = queryOptions({
  queryKey: [...RECRUITMENTS_KEY, "mine"],
  queryFn: fetchMyRecruitments,
});

export const appliedRecruitmentsQuery = queryOptions({
  queryKey: [...RECRUITMENTS_KEY, "applied"],
  queryFn: fetchAppliedRecruitments,
});

export const applicantsQuery = (id: number) =>
  queryOptions({
    queryKey: [...RECRUITMENTS_KEY, id, "applicants"],
    queryFn: () => fetchApplicants(id),
  });

export const recruitmentQuery = (id: number) =>
  queryOptions({
    queryKey: [...RECRUITMENTS_KEY, id],
    queryFn: () => fetchRecruitment(id),
  });

export const myProductsQuery = queryOptions({
  queryKey: ["myProducts"],
  queryFn: fetchMyProducts,
});

export const PRODUCT_REVIEWS_KEY = ["productReviews"] as const;
export const appealSourceQuery = (
  companyId: number,
  id: number,
  expectedToken?: string,
) =>
  queryOptions({
    queryKey: [...PRODUCT_REVIEWS_KEY, "appeal", companyId, id, expectedToken],
    queryFn: async ({ client, signal }) => {
      // 이전 내역의 기준 번호는 제외되므로 바로 다음 번호부터 거꾸로 읽는다.
      const page = await noticeLost(
        client,
        fetchSubmissions(companyId, id + 1, { expectedToken, signal }),
      );
      return (
        page.submissions.find(
          (s) =>
            s.submissionId === id && s.status === "REJECTED" && !s.originalId,
        ) ?? null
      );
    },
    gcTime: 0,
  });

export const submissionsQuery = (companyId: number, expectedToken?: string) =>
  infiniteQueryOptions({
    queryKey: [...PRODUCT_REVIEWS_KEY, "mine", companyId, expectedToken],
    queryFn: ({ client, signal, pageParam }) =>
      noticeLost(
        client,
        fetchSubmissions(companyId, pageParam, { expectedToken, signal }),
      ),
    initialPageParam: null as number | null,
    getNextPageParam: (page) => page.nextBefore,
    gcTime: 0,
  });
export const productReviewsQuery = (
  adminId: number,
  status: ReviewStatus,
  query: string,
  page: number,
  expectedToken?: string,
) =>
  queryOptions({
    queryKey: [
      ...PRODUCT_REVIEWS_KEY,
      "admin",
      adminId,
      expectedToken,
      status,
      query,
      page,
    ],
    queryFn: ({ client, signal }) =>
      noticeLost(
        client,
        fetchProductReviews(adminId, status, query, page, {
          expectedToken,
          signal,
        }),
      ),
    gcTime: 0,
  });

export const reviewActionsQuery = (
  adminId: number,
  id: number,
  expectedToken?: string,
) =>
  infiniteQueryOptions({
    queryKey: [...PRODUCT_REVIEWS_KEY, "actions", adminId, expectedToken, id],
    queryFn: ({ client, signal, pageParam }) =>
      noticeLost(
        client,
        fetchReviewActions(adminId, id, pageParam, { expectedToken, signal }),
      ),
    initialPageParam: null as number | null,
    getNextPageParam: (page) => page.nextBefore,
    gcTime: 0,
  });

export const reviewDetailsQuery = (
  adminId: number,
  id: number,
  expectedToken?: string,
) =>
  queryOptions({
    queryKey: [...PRODUCT_REVIEWS_KEY, "detail", adminId, expectedToken, id],
    queryFn: ({ client, signal }) =>
      noticeLost(
        client,
        fetchReviewDetails(adminId, id, { expectedToken, signal }),
      ),
    gcTime: 0,
  });

export const myProductQuery = (id: number) =>
  queryOptions({
    queryKey: [...myProductsQuery.queryKey, id],
    queryFn: () => fetchMyProduct(id),
    // 재고는 본 값에서 늘리거나 줄인 만큼만 바뀐다. 창을 다시 열 때 읽지 못하면 옛 재고를 보이지 않고 오류를 보인다.
    gcTime: 0,
  });

export const productChoicesQuery = queryOptions({
  queryKey: ["productChoices"],
  queryFn: fetchProductChoices,
});

export const productFormQuery = (kindId: number | null) =>
  queryOptions({
    queryKey: ["productForm", kindId],
    queryFn: () => fetchProductForm(kindId),
  });

export const popularTagsQuery = (kindId: number | null) =>
  queryOptions({
    queryKey: ["popularTags", kindId],
    queryFn: kindId === null ? skipToken : () => fetchPopularTags(kindId),
  });

export const searchQuery = (sentence: string) =>
  infiniteQueryOptions({
    queryKey: ["search", sentence],
    queryFn: async ({ pageParam }) => ({
      ...(await searchBySentence(sentence, pageParam)),
      foundAt: Date.now(),
    }),
    initialPageParam: null as string | null,
    // 이미 사용한 위치가 다시 오면 자동으로 같은 묶음을 계속 요청하지 않는다.
    getNextPageParam: ({ next }, _pages, _cursor, seen) =>
      seen.includes(next) ? null : next,
    // 방송을 보고 돌아왔을 때 보던 결과가 바뀌지 않게 한다. 끝난 방송은 화면이 따로 내린다.
    staleTime: 60_000,
  });

/** 상품이 새로 올라오면 아래 둘을 함께 다시 읽는다. */
export const PRODUCTS_KEY = ["products"];
const PRODUCT_LIST_KEY = [...PRODUCTS_KEY, "list"];

export const productsQuery = (
  filter: ProductFilter = { category: null, kindId: null },
) =>
  infiniteQueryOptions({
    queryKey: [...PRODUCT_LIST_KEY, filter],
    queryFn: ({ pageParam }) => fetchProducts(filter, pageParam),
    initialPageParam: null as string | null,
    getNextPageParam: ({ nextBefore }, _pages, _cursor, seen) =>
      seen.includes(nextBefore) ? null : nextBefore,
    // 상세를 보고 돌아왔을 때 펼쳐 둔 묶음을 모두 다시 읽지 않게 한다.
    staleTime: 60_000,
  });

export const productKindsQuery = queryOptions({
  queryKey: [...PRODUCTS_KEY, "kinds"],
  queryFn: fetchProductKinds,
  staleTime: 60_000,
});

export const ADDRESSES_KEY = ["addresses"];

export const addressesQuery = (memberId: number) =>
  queryOptions({
    queryKey: [...ADDRESSES_KEY, memberId],
    queryFn: ({ signal }) => fetchAddresses(memberId, signal),
    // 다른 탭에서 고친 것이 돌아오면 바로 보이게 한다.
    refetchOnWindowFocus: true,
    // 개인정보라 화면을 떠나면 남겨 두지 않는다.
    gcTime: 0,
  });

export const OPTIONAL_INFO_KEY = ["optionalInfo"];

export const optionalInfoQuery = (memberId: number) =>
  queryOptions({
    queryKey: [...OPTIONAL_INFO_KEY, memberId],
    queryFn: ({ signal }) => fetchOptionalInfo(memberId, signal),
    // 개인정보라 화면을 떠나면 남겨 두지 않는다.
    gcTime: 0,
  });

export const inquiryListQuery = (access: InquiryAccess) =>
  infiniteQueryOptions({
    queryKey: ["sellerOrders", access.memberId, access.session, "inquiries"],
    queryFn: ({ pageParam, signal }) =>
      fetchInquiries(access, pageParam, signal),
    initialPageParam: null as number | null,
    getNextPageParam: ({ nextBefore }) => nextBefore,
    gcTime: 0,
  });

export const conversationQuery = (target: InquiryTarget) =>
  queryOptions({
    queryKey: [
      target.memberId === target.companyId ? "sellerOrders" : "myOrders",
      target.memberId,
      target.session,
      "conversation",
      target.orderId,
      target.companyId,
    ],
    queryFn: ({ signal }) => fetchConversation(target, signal),
    gcTime: 0,
  });

export const sellerOrdersQuery = (
  companyId: number,
  session: string | undefined,
  status: SellerStatus,
) =>
  infiniteQueryOptions({
    queryKey: ["sellerOrders", companyId, session, status],
    queryFn: ({ pageParam, signal }) =>
      fetchSellerOrders(companyId, session, status, pageParam, signal),
    initialPageParam: null as number | null,
    getNextPageParam: ({ nextBefore }) => nextBefore,
    refetchOnWindowFocus: true,
    gcTime: 0,
  });

export const myOrdersQuery = (buyerId: number, sessionToken?: string) =>
  infiniteQueryOptions({
    queryKey: ["myOrders", buyerId],
    queryFn: ({ pageParam, signal }) =>
      fetchMyOrders(buyerId, pageParam, {
        expectedToken: sessionToken,
        signal,
      }),
    initialPageParam: null as number | null,
    getNextPageParam: ({ nextBefore }) => nextBefore,
    // 방송을 보는 탭에서 사고 돌아오면 새 주문도 보인다.
    refetchOnWindowFocus: true,
    gcTime: 0,
  });

/** 뒤에 회원과 세션을 붙인다. 한 탭에서는 새로 고칠 때까지 하나뿐이라, 바꾸거나 버릴 때는 이 이름표만 쓴다. */
export const CART_KEY = ["cart"];

export const cartQuery = (buyerId: number, sessionToken?: string) =>
  queryOptions({
    queryKey: [...CART_KEY, buyerId, sessionToken],
    queryFn: ({ client, signal }) =>
      noticeLost(
        client,
        fetchCart(buyerId, { expectedToken: sessionToken, signal }),
      ),
    // 방송을 보는 창에서 담고 이 창으로 돌아오면 바로 보이게 한다.
    refetchOnWindowFocus: true,
    gcTime: 0,
  });

export const INQUIRIES = ["inquiries"];
export const inquiryVoiceQuery = (seller: number, inquiry: number) =>
  queryOptions({
    queryKey: ["inquiry-voice", seller, inquiry],
    queryFn: ({ signal, client }) =>
      noticeLost(
        client,
        voiceAvailable(
          seller,
          inquiry,
          client.getQueryData(notificationSessionQuery.queryKey)?.token,
          signal,
        ),
      ),
    refetchOnWindowFocus: true,
    refetchInterval: (query) => (query.state.data?.enabled ? 5000 : false),
    retry: false,
    gcTime: 0,
  });
export const officialQasQuery = (productId: number) =>
  queryOptions({
    queryKey: ["officialQas", productId],
    queryFn: ({ signal }) => officialQas(productId, signal),
    refetchOnWindowFocus: true,
    gcTime: 0,
  });

export const inquiriesQuery = (
  scope: Inbox,
  memberId: number,
  token?: string,
  broadcastId?: number,
) =>
  infiniteQueryOptions({
    queryKey: [...INQUIRIES, scope, memberId, token, broadcastId],
    initialPageParam: null as number | null,
    queryFn: ({ client, pageParam, signal }) =>
      noticeLost(
        client,
        listInquiries(scope, memberId, token, pageParam, signal, broadcastId),
      ),
    getNextPageParam: (page) => page.nextCursor,
    refetchOnWindowFocus: true,
    gcTime: 0,
  });

export const inquiryQuery = (id: number, memberId: number, token?: string) =>
  queryOptions({
    queryKey: [...INQUIRIES, "detail", id, memberId, token],
    queryFn: ({ client, signal }) =>
      noticeLost(
        client,
        readInquiry<Inquiry>(memberId, "/inquiries/" + id, token, signal),
      ),
    gcTime: 0,
  });

export const WISH_IDS_KEY = ["wishIds"];
export const WISHES_KEY = ["wishes"];

export const wishIdsQuery = (buyerId: number, sessionToken?: string) =>
  queryOptions({
    queryKey: [...WISH_IDS_KEY, buyerId, sessionToken],
    queryFn: ({ client, signal }) =>
      noticeLost(
        client,
        fetchWishIds(buyerId, { expectedToken: sessionToken, signal }),
      ),
    refetchOnWindowFocus: true,
    gcTime: 0,
  });

export const wishesQuery = (buyerId: number, sessionToken?: string) =>
  queryOptions({
    queryKey: [...WISHES_KEY, buyerId, sessionToken],
    queryFn: ({ client, signal }) =>
      noticeLost(
        client,
        fetchWishes(buyerId, { expectedToken: sessionToken, signal }),
      ),
    // 찜 목록에서 해제한 카드를 자리에 남겨 두므로 창 전환만으로 목록을 지우지 않는다.
    gcTime: 0,
  });

export type WishNotice = { kind: "login" } | { kind: "error"; error: ApiError };

/** 하트를 누른 뒤 화면 아래에 띄우는 안내. 다른 페이지로 옮겨 가면 지운다. */
export const wishNoticeQuery = queryOptions({
  queryKey: ["wishNotice"],
  queryFn: (): WishNotice | null => null,
  enabled: false,
  initialData: (): WishNotice | null => null,
  gcTime: Infinity,
});

export const productQuery = (id: number) =>
  queryOptions({
    queryKey: ["product", id],
    queryFn: () => fetchProduct(id),
  });

export const timelineKeyQuery = queryOptions({
  queryKey: ["admin", "timelineKey"],
  queryFn: readTimelineKey,
  gcTime: 0,
});

export const showcaseKey = ["showcase"] as const;
export const replaysQuery = (productId?: number) =>
  queryOptions({
    queryKey: [...showcaseKey, "replays", productId],
    queryFn: () => fetchReplays(productId),
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
    refetchInterval: 30_000,
    gcTime: 0,
  });

const profileInterval = (profile?: PublicProfile) =>
  profile?.broadcasts.some((show) => !show.endedAt) ? 10_000 : 30_000;

export const profileQuery = (id: number) =>
  infiniteQueryOptions({
    queryKey: [...showcaseKey, "profile", id],
    queryFn: ({ pageParam }) => fetchProfile(id, pageParam),
    initialPageParam: null as number | null,
    getNextPageParam: (page) => page.nextBefore,
    refetchOnWindowFocus: ({ state }) =>
      !state.data || state.data.pages.length === 1,
    refetchOnReconnect: ({ state }) =>
      !state.data || state.data.pages.length === 1,
    refetchInterval: ({ state }) =>
      state.data && state.data.pages.length > 1
        ? false
        : profileInterval(state.data?.pages[0]),
    gcTime: 0,
  });

// 펼친 목록을 주기적으로 다시 읽으면 페이지 수만큼 요청이 나간다.
export const profileCheckQuery = (id: number, expanded: boolean) =>
  queryOptions({
    queryKey: [...showcaseKey, "profileCheck", id],
    queryFn: () => fetchProfile(id, null),
    enabled: expanded,
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
    refetchInterval: ({ state }) => profileInterval(state.data),
    gcTime: 0,
  });

/** 공개 상태 변경과 삭제는 같은 목록과 시청 주소에 영향을 준다. */
export function refreshReplay(
  client: QueryClient,
  id: number,
  state: "PRIVATE" | "PUBLIC" | "DELETED",
) {
  // 저장 직후 목록 재조회가 지연돼도 방금 처리한 방송에 이전 동작을 표시하지 않는다.
  client.setQueriesData<EndedPage>(
    { queryKey: endedBroadcastsKey },
    (data) =>
      data && {
        ...data,
        broadcasts: data.broadcasts.map((item) =>
          item.id !== id
            ? item
            : {
                ...item,
                replayHidden: state === "PRIVATE",
                replay: state === "DELETED" ? "DELETED" : item.replay,
              },
        ),
      },
  );
  for (const queryKey of [
    showcaseKey,
    endedBroadcastsKey,
    myBroadcastsQuery.queryKey,
    broadcastQuery(id).queryKey,
    timelineQuery(id, "ENDED").queryKey,
  ]) {
    void client.invalidateQueries({ queryKey });
  }
}

export const productModelQuery = (url: string | undefined) =>
  queryOptions({
    queryKey: ["productModel", url],
    queryFn: url
      ? async ({ signal }) => {
          // StrictMode가 같은 화면을 바로 다시 열면 취소된 요청은 전송 전에 거른다.
          await Promise.resolve();
          signal.throwIfAborted();
          return fetchProductModel(url, signal);
        }
      : skipToken,
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  });
