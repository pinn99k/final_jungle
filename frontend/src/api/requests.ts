import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { removeSampleBroadcast } from "./broadcasts";
import { ApiError } from "./client";
import { isSample } from "./isSample";
import type { Product } from "./products";
import { sampleRequests } from "./sampleRequests";

export type Applicant = { host: string; intro: string };

// 화면에 필요한 값만 적었다. API 모양을 제안하는 것이 아니다.
export type BroadcastRequest = {
  id: number;
  title: string;
  company: string;
  startsAt: string;
  minutes: number;
  products: Product[];
  pay: string;
  /** 모집 마감 */
  deadline: string;
  /** 방송에서 지켜야 할 것 */
  guide: string;
  applicants: Applicant[];
  /** 선정된 쇼호스트와 만들어진 방송. 없으면 '모집 중'이다. */
  confirmed?: { host: string; broadcastId: number };
};

// 로그인(#95)이 생기면 로그인한 사람으로 바꾼다.
export const sampleHost = "하윤";

// 의뢰 API를 붙일 때는 이 파일만 바꾼다. 그 전에는 예시 실행에서만 값이 있고,
// 바꾼 값은 새로고침하면 처음으로 돌아간다.
let requests: BroadcastRequest[] = isSample ? sampleRequests : [];

export function useRequests() {
  return useQuery({
    queryKey: ["requests"],
    queryFn: () => requests,
    enabled: isSample,
  });
}

export function useRequest(id: string) {
  return useQuery({
    queryKey: ["requests", id],
    queryFn: () => findRequest(id),
    enabled: isSample,
  });
}

export function useApply(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (intro: string) =>
      changeRequest(id, ({ applicants }) => ({
        applicants: [...applicants, { host: sampleHost, intro }],
      })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["requests"] }),
  });
}

/** 선정된 쇼호스트가 방송 전에 취소한다. 의뢰는 다시 모집 중이 된다(plan.md 4.1). */
export function useCancelConfirmed() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, confirmed }: BroadcastRequest) => {
      if (!confirmed) return;
      changeRequest(id, ({ applicants }) => ({
        confirmed: undefined,
        applicants: applicants.filter(({ host }) => host !== confirmed.host),
      }));
      removeSampleBroadcast(confirmed.broadcastId);
    },
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ["requests"] }),
        queryClient.invalidateQueries({ queryKey: ["broadcasts"] }),
      ]),
  });
}

function changeRequest(
  id: number,
  change: (request: BroadcastRequest) => Partial<BroadcastRequest>,
) {
  requests = requests.map((item) =>
    item.id === id ? { ...item, ...change(item) } : item,
  );
}

function findRequest(id: string) {
  const request = requests.find((item) => String(item.id) === id);
  if (!request) throw new ApiError("NOT_FOUND", "없는 의뢰예요.");
  return request;
}

export const hasApplied = (request: BroadcastRequest, host: string) =>
  request.applicants.some((applicant) => applicant.host === host);
