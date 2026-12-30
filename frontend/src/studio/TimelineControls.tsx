import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { timelineSettingsQuery } from "../api/queries";
import { setTimeline } from "../api/timeline";
import { NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

export function TimelineControls({ id }: { id: number }) {
  const query = timelineSettingsQuery(id);
  const client = useQueryClient();
  const { data, error, isFetchedAfterMount } = useQuery({
    ...query,
    refetchInterval: 15000,
    refetchOnWindowFocus: true,
  });
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const unavailable = data?.stopReason === "UNAVAILABLE";
  const reason =
    data?.stopReason &&
    {
      UNAVAILABLE:
        "음성 인식과 AI 연결이 필요해요. 운영자에게 설정을 확인해 주세요.",
      FAILED:
        "분석이 중단됐어요. 상품은 직접 바꿀 수 있어요. 연결을 확인한 뒤 다시 켜 주세요.",
      LIMIT: "분석 비용 한도에 도달했어요. 상품을 직접 바꿔 주세요.",
    }[data.stopReason];
  const enabled = !!data?.enabled;
  const automatic = !!data?.autoSwitch;
  async function change(on: boolean, auto: boolean) {
    setBusy(true);
    setMessage("");
    try {
      await setTimeline(id, on, auto);
    } catch {
      setMessage(
        "설정을 바꾸지 못했어요. 운영자에게 AI 연결 상태를 확인해 주세요.",
      );
    } finally {
      await client.invalidateQueries({ queryKey: query.queryKey });
      setBusy(false);
    }
  }
  const status = !isFetchedAfterMount
    ? "확인 중"
    : error
      ? "상태 확인 필요"
      : unavailable
        ? "연결 필요"
        : reason
          ? "수동 진행 중"
          : automatic
            ? "자동 전환 중"
            : enabled
              ? "목차 생성 중"
              : "꺼짐";
  return (
    <details className="group/timeline border-y border-gray-200 px-4 text-body-14 lg:px-0">
      <summary
        className={`flex min-h-12 cursor-pointer list-none items-center justify-between gap-2 font-bold [&::-webkit-details-marker]:hidden ${FOCUS}`}
      >
        <span
          aria-live="polite"
          className="flex flex-1 items-center justify-between gap-2"
        >
          AI 타임라인
          <span
            className={`inline-flex items-center gap-1.5 text-caption-13 ${reason || error ? "text-warning" : enabled ? "text-brand-600" : "text-gray-500"}`}
          >
            <span className="sr-only"> · </span>
            {enabled && !error && (
              <span className="size-1.5 rounded-full bg-brand-600" />
            )}
            {status}
          </span>
        </span>
        <NextIcon className="size-4 rotate-90 group-open/timeline:-rotate-90 motion-safe:transition-transform" />
      </summary>
      {reason && (
        <p role="status" className="mb-2 text-warning">
          {reason}
        </p>
      )}
      {!unavailable && (
        <p className="break-keep text-gray-500">
          켜면 개인정보를 가린 자막과 상품명을 Ollama에 보내고 자막과 목차를
          최대 7일 보관해요. 비용 한도나 오류로 중단되면 상품을 직접 바꿔
          주세요.
        </p>
      )}
      <fieldset
        disabled={busy || !isFetchedAfterMount || !data || unavailable}
        className="pb-3"
      >
        <label className="flex min-h-12 cursor-pointer items-center gap-2 font-bold">
          <input
            type="checkbox"
            className="size-5 shrink-0 accent-brand-600"
            checked={enabled}
            onChange={(e) => change(e.target.checked, false)}
          />
          주제별 목차 만들기
        </label>
        {enabled && (
          <>
            <p className="border-t border-gray-100 pt-2 break-keep text-warning">
              자동 전환은 시청자의 구매 대상도 바꿔요. 잘못 바뀌면 아래에서
              상품을 직접 선택해 주세요.
            </p>
            <label className="flex min-h-12 cursor-pointer items-center gap-2 font-bold">
              <input
                type="checkbox"
                className="size-5 shrink-0 accent-brand-600"
                checked={automatic}
                onChange={(e) => change(true, e.target.checked)}
              />
              소개 상품 자동 전환
            </label>
          </>
        )}
        {message && (
          <p role="alert" className="text-warning">
            {message}
          </p>
        )}
      </fieldset>
    </details>
  );
}
