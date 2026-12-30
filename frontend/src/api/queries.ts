import {
  infiniteQueryOptions,
  QueryClient,
  queryOptions,
  skipToken,
} from "@tanstack/react-query";
import { fetchEndedBroadcasts, fetchWarningRecords } from "./admin";
import { fetchAiAvailability, fetchAiBroadcast } from "./aiBroadcasts";
import {
  fetchBroadcast,
  fetchBroadcastComparison,
  fetchBroadcastReport,
  fetchHosts,
  fetchLiveBroadcasts,
  fetchLiveMetrics,
  fetchMyBroadcasts,
  fetchReview,
  fetchSpeechListening,
  fetchSpeechWarnings,
  type LiveBroadcast,
} from "./broadcasts";
import { clock } from "../live/clock";
import { lookAgain } from "../studio/lookAgain";
import type { ApiError } from "./client";
import {
  fetchMyProducts,
  fetchPopularTags,
  fetchProduct,
  fetchProductChoices,
  fetchProductForm,
  fetchProductKinds,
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
import { fetchMyOrders } from "./orders";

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

export const endedBroadcastsQuery = queryOptions({
  queryKey: ["endedBroadcasts"],
  queryFn: fetchEndedBroadcasts,
});

export const warningRecordsQuery = queryOptions({
  queryKey: ["warningRecords"],
  queryFn: fetchWarningRecords,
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

/** 글을 올리거나 마감하거나 지원하면 아래를 함께 다시 읽는다. */
export const RECRUITMENTS_KEY = ["recruitments"];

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
    initialPageParam: null as number | null,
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

export const productQuery = (id: number) =>
  queryOptions({
    queryKey: ["product", id],
    queryFn: () => fetchProduct(id),
  });
