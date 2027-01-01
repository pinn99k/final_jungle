import "./sellerTimeline.css";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  broadcastQuery,
  chaptersQuery,
  metricsUnavailable as hostAccessLost,
  timelineSettingsQuery,
} from "../api/queries";
import {
  type TimelineAnalysis,
  type TimelineSettings,
  setTimeline,
} from "../api/timeline";
import type { Live } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { elapsed } from "../ui/format";
import { AiIcon, PlusIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { ChapterEditor, type Selection, TimelineDialog } from "./ChapterEditor";
import { ChapterHistory } from "./ChapterHistory";
import { HostProducts } from "./HostProducts";
import type { Introduce } from "./useIntroduce";

type Props = {
  id: number;
  live: boolean;
  connection: Live;
  hears: boolean;
  muted: boolean;
  products: Introduce;
};

const reasons = {
  UNAVAILABLE: "AI 연결을 확인할 수 없어요. 운영자에게 문의해 주세요.",
  FAILED: "분석 오류로 기록을 멈췄어요. 다시 켜서 시도해 주세요.",
  LIMIT: "방송별 또는 일일 분석 한도에 도달했어요.",
};

function analysisStatus(
  data: TimelineSettings,
  live: boolean,
  hears: boolean,
  muted: boolean,
  selected: boolean,
) {
  if (data.stopReason === "UNAVAILABLE") return "AI 연결 중단";
  if (!data.speechAvailable) return "음성 인식 꺼짐";
  if (!live) return "방송 시작 대기";
  if (data.analyzing) return "AI 분석 중";
  if (data.waiting) return `분석 대기 · 자막 ${data.waiting}개`;
  if (!selected)
    return "자유 토크 중 · 소개할 상품을 선택하면 기록을 시작해요.";
  if (muted) return "마이크 꺼짐 · 새 음성이 들어오지 않아요.";
  if (!hears) return "음성 연결 대기";
  return data.lastCaptionMs === null ? "첫 발화 대기" : "다음 발화 대기";
}

function Result({
  result,
  products,
}: {
  result: TimelineAnalysis;
  products: Introduce;
}) {
  const item = products.products.find((p) => p.id === result.productId);
  return (
    <div className="host-analysis text-caption-13">
      <p className="flex items-center gap-2">
        <span className="shrink-0 font-bold tabular-nums">
          최근 분석 · {elapsed(result.offsetMs)}
        </span>
        {item && (
          <span className="truncate" title={item.name}>
            {item.name}
          </span>
        )}
      </p>
      <p className="mt-0.5 break-keep font-bold">
        {result.topics.length
          ? result.topics.join(", ")
          : "새로 찾은 주제 없음"}
      </p>
    </div>
  );
}

function useTimeline({ id, live, connection }: Props) {
  const settings = timelineSettingsQuery(id);
  const chapters = chaptersQuery(id);
  const query = useQuery({
    ...settings,
    refetchInterval: (q) => (live && q.state.data?.enabled ? 3000 : 15000),
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });
  const data = query.isFetchedAfterMount ? query.data : undefined;
  const marks = useQuery({
    ...chapters,
    enabled: live,
    refetchInterval: data?.enabled ? 10000 : 30000,
    refetchOnWindowFocus: true,
  });
  useReadAgain(connection, settings.queryKey);
  useReadAgain(connection, chapters.queryKey);
  return { query, marks, data, settings };
}

export function TimelineControls(props: Props) {
  const client = useQueryClient();
  const { id, live } = props;
  const state = useTimeline(props);
  const { query, marks } = state;
  // 권한 거절 뒤 통신 오류가 오면 캐시에 남은 과거 성공 응답을 다시 보여 주지 않는다.
  const [deniedAt, setDeniedAt] = useState(0);
  const denied = Math.max(
    hostAccessLost(query.error) ? query.errorUpdatedAt : 0,
    hostAccessLost(marks.error) ? marks.errorUpdatedAt : 0,
  );
  if (denied > deniedAt) setDeniedAt(denied);
  const blocked =
    denied > 0 ||
    (deniedAt > 0 &&
      (query.dataUpdatedAt <= deniedAt ||
        (live && marks.dataUpdatedAt <= deniedAt)));
  useEffect(() => {
    if (blocked) void client.invalidateQueries(broadcastQuery(id));
  }, [client, id, blocked]);

  if (blocked)
    return (
      <section className="host-timeline" aria-label="타임라인">
        <div className="host-mode">
          <p role="alert" className="text-warning">
            이 방송의 타임라인을 관리할 수 없어요.
          </p>
          <Button
            tone="plain"
            disabled={query.isFetching || marks.isFetching}
            onClick={() => {
              void query.refetch();
              if (live) void marks.refetch();
            }}
          >
            다시 확인
          </Button>
        </div>
      </section>
    );

  // 권한이 사라지면 수정 중인 내용도 함께 지운다.
  return <TimelinePanel {...props} key={id} state={state} />;
}

function TimelinePanel({
  id,
  live,
  products,
  hears,
  muted,
  state,
}: Props & { state: ReturnType<typeof useTimeline> }) {
  const client = useQueryClient();
  const { query, marks, data, settings } = state;
  const [history, setHistory] = useState(false);
  const [selection, setSelection] = useState<Selection>();
  const [confirm, setConfirm] = useState<string>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const entries =
    live && marks.isFetchedAfterMount ? marks.data?.marks : undefined;
  const ready = !!data && !busy;
  const reason = data?.stopReason && reasons[data.stopReason];
  const [disclosed, setDisclosed] = useState(false);
  const paused =
    data && (!data.speechAvailable || data.stopReason === "UNAVAILABLE");
  const last = data?.lastAnalysis;
  const excluded = data?.lastExcludedMs;
  const current = products.current;
  const recording = !!data?.enabled && !paused;
  const adding =
    ready && recording && products.introducing && current && !products.busy;
  useEffect(() => {
    if (live && (last || current?.eventId))
      void client.invalidateQueries(chaptersQuery(id));
  }, [client, id, live, last, current?.eventId]);
  useEffect(() => {
    if (!message) return;
    const timer = window.setTimeout(() => setMessage(""), 4000);
    return () => window.clearTimeout(timer);
  }, [message]);

  async function change(on: boolean, revision: string) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await setTimeline(id, on, revision);
      if (on) setDisclosed(true);
      if (live) void client.invalidateQueries(chaptersQuery(id));
    } catch (failure) {
      setError(
        failure instanceof ApiError && failure.code === "INVALID_STATE"
          ? failure.message
          : "기록 설정을 바꾸지 못했어요. 현재 설정을 다시 확인해 주세요.",
      );
    } finally {
      await client.invalidateQueries(settings);
      setConfirm(undefined);
      setBusy(false);
    }
  }

  return (
    <section className="host-timeline" aria-labelledby="host-timeline-title">
      <div className="host-heading flex flex-wrap items-center justify-between gap-2">
        <h2
          id="host-timeline-title"
          className="flex items-center gap-1.5 text-title-16 font-extrabold"
        >
          <AiIcon className="size-5 text-brand-600" />
          AI 타임라인
        </h2>
        <button
          className={`host-toggle ${FOCUS}`}
          type="button"
          role="switch"
          aria-labelledby="host-timeline-title"
          aria-describedby="host-recording-status"
          aria-checked={!!data?.enabled}
          disabled={
            !ready || (!data.enabled && (paused || data.stopReason === "LIMIT"))
          }
          onClick={() => {
            if (!data) return;
            if (data.enabled || disclosed)
              void change(!data.enabled, data.revision);
            else setConfirm(data.revision);
          }}
        >
          {data ? (data.enabled ? "켜짐" : "꺼짐") : "확인 중"}
          <span aria-hidden="true" />
        </button>
      </div>
      <div
        className="host-status text-body-14 break-keep"
        id="host-recording-status"
      >
        {query.error ? (
          <p
            role="alert"
            className="flex items-center justify-between gap-2 text-warning"
          >
            {data
              ? "설정 갱신이 늦어지고 있어요."
              : "타임라인 설정을 읽지 못했어요."}
            <button
              className={`min-h-11 shrink-0 px-1 font-bold underline ${FOCUS}`}
              disabled={query.isFetching}
              onClick={() => query.refetch()}
            >
              다시 확인
            </button>
          </p>
        ) : !data ? (
          <p role="status">설정을 확인하고 있어요.</p>
        ) : busy ? (
          <p role="status">기록 설정을 바꾸고 있어요.</p>
        ) : data.enabled ? (
          <p role="status" className="flex items-center gap-2 font-bold">
            <span
              className={`size-2 shrink-0 rounded-full ${live && hears && !muted && !paused && products.introducing ? "bg-success" : "bg-gray-500"}`}
            />
            {analysisStatus(data, live, hears, muted, !!products.introducing)}
          </p>
        ) : (
          <p className="text-gray-500">
            상품을 바꿔도 목차를 남기지 않아요. 켜면 그때부터 기록해요.
          </p>
        )}
        {reason ? (
          <p role="status" className="mt-1 text-warning">
            {reason} 상품은 직접 바꿀 수 있어요.
          </p>
        ) : (
          paused && (
            <p className="mt-1 text-warning">
              운영자가 음성 인식을 켜야 기록할 수 있어요. 상품은 직접 바꿀 수
              있어요.
            </p>
          )
        )}
        {data?.enabled &&
          excluded != null &&
          (data.lastCaptionMs == null || excluded >= data.lastCaptionMs) && (
            <p className="mt-1 text-warning">
              {elapsed(excluded)} 구간은 개인정보 보호를 위해 제외했어요.
            </p>
          )}
        {data?.enabled && last && <Result result={last} products={products} />}
        {error && (
          <p role="alert" className="mt-1 text-danger">
            {error}
          </p>
        )}
      </div>

      {live && (
        <div className="host-switcher">
          <div role="group" aria-label="관리 목록" className="flex gap-2">
            <button
              className={FOCUS}
              aria-pressed={!history}
              onClick={() => setHistory(false)}
            >
              상품 <span>{products.products.length}</span>
            </button>
            <button
              className={FOCUS}
              aria-pressed={history}
              onClick={() => setHistory(true)}
            >
              목차 <span>{entries?.length ?? "–"}</span>
            </button>
          </div>
          {recording && (
            <Button
              tone="plain"
              className="gap-1 px-2! text-body-14!"
              disabled={!adding}
              onClick={() => {
                if (data && products.introducing && current)
                  setSelection({
                    item: products.introducing,
                    eventId: current.eventId,
                    revision: data.revision,
                  });
              }}
            >
              <PlusIcon className="size-4" />
              주제 추가
            </Button>
          )}
        </div>
      )}
      <div className="host-list" key={history ? "chapters" : "products"}>
        {!history || !live ? (
          <HostProducts products={products} monitoring={false} live={live} />
        ) : (
          <ChapterHistory
            data={marks.isFetchedAfterMount ? marks.data : undefined}
            products={products}
            recording={recording}
            ready={ready}
            error={!!marks.error}
            retry={() => marks.refetch()}
            edit={(original) => setSelection({ original })}
          />
        )}
      </div>
      {message && !confirm && !selection && (
        <p className="host-receipt" role="status">
          {message}
        </p>
      )}

      {confirm !== undefined && (
        <TimelineDialog
          title="AI 타임라인을 켤까요?"
          busy={busy}
          close={() => setConfirm(undefined)}
        >
          <p className="break-keep">
            <b>상품은 직접 선택해 주세요.</b> 설명을 시작하기 전에 고르면 AI가
            해당 상품의 설명을 듣고 주제별 목차를 만들어요.
          </p>
          <p className="my-3 break-keep">
            끄면 기록이 멈추고 기존 목차는 남아요. 다시 켜면 그 시점부터
            기록해요.
          </p>
          <p className="text-body-14 break-keep text-gray-500">
            개인정보를 가린 자막과 상품명을 Ollama에 보내요. 자막과 목차는 최대
            7일 보관해요.
          </p>
          <div className="mt-5 flex justify-end gap-2">
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => setConfirm(undefined)}
            >
              취소
            </Button>
            <Button disabled={busy} onClick={() => change(true, confirm)}>
              {busy ? "변경 중" : "기록 켜기"}
            </Button>
          </div>
        </TimelineDialog>
      )}
      {selection && data && (
        <ChapterEditor
          id={id}
          topics={data.topics}
          recordingRevision={recording ? data.revision : undefined}
          selection={selection}
          state={products}
          close={() => setSelection(undefined)}
          saved={(text) => {
            setSelection(undefined);
            setMessage(text);
          }}
        />
      )}
    </section>
  );
}
