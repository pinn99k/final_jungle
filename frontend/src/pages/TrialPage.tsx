import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type CSSProperties, useState } from "react";
import {
  startTrial,
  stopTrial,
  type Trial,
  type TrialBlocked,
  type TrialEnd,
  type Trials,
  type TrialStep,
} from "../api/aiTrials";
import type { ApiError } from "../api/client";
import { trialsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { BroadcastThumbnail } from "../broadcast/Poster";
import { elapsed, won } from "../ui/format";
import { Button, Notice, PageTitle } from "../ui/parts";
import { useNow } from "../ui/useNow";
import { BroadcastPage } from "./BroadcastPage";

/** 서버(AiTrialService)와 같은 수. */
const MOST = 3;

const BLOCKED: Record<TrialBlocked, string> = {
  OFF: "이 서버에서는 시험 시나리오를 켜지 않았어요.",
  ENGINE: "AI 서버가 답하지 않아요. 켜져 있는지 확인해 주세요.",
  WRITER: "AI 서버에 대본을 쓸 AI가 정해져 있지 않아요.",
  KEY: "AI 서버에 AI 키가 없어요.",
  MODEL: "AI 서버에 진행자로 쓸 AI 모델이 정해져 있지 않아요.",
  CAP: "AI 서버에 하루에 쓸 돈이 정해져 있지 않아요.",
  VOICE: "목소리를 여는 중이거나, AI 서버에 목소리가 없어요.",
  MONEY:
    "오늘 쓸 수 있는 돈이 한 번 시험할 만큼 남지 않았어요. 밤 12시가 지나면 다시 켤 수 있어요.",
  PRODUCT: "남은 재고가 있는 상품이 없어요.",
};

const ENDED: Record<TrialEnd, string> = {
  DONE: "시험 방송이 끝났어요.",
  STOPPED: "시험을 멈췄어요.",
  SCRIPT: "AI가 대본을 쓰지 못해 멈췄어요. 다시 누르면 처음부터 새로 써요.",
  HOST: "AI나 목소리가 답하지 않았어요.",
  MONEY: "오늘 쓸 수 있는 돈이 모자라 멈췄어요.",
  LATE: "준비가 너무 오래 걸려 멈췄어요.",
};

const STEPS: [TrialStep, string][] = [
  ["WRITING", "대본 쓰는 중"],
  ["VOICING", "목소리 준비 중"],
  ["LIVE", "방송 중"],
];

const dollars = (usd: number) => `${usd.toFixed(2)}달러`;

/** 시험 시나리오(R-1005). 한 번 누르면 진짜 AI가 대본을 쓰고, 그 대본으로 5분짜리 방송을 켠다. */
export function TrialPage() {
  const member = useMember();
  const { data, error, refetch, dataUpdatedAt } = useQuery({
    ...trialsQuery,
    enabled: !!member,
  });
  // 끝난 뒤에도 누른 기록을 읽을 수 있게, 닫을 때까지 방송 화면을 둔다.
  const [closed, close] = useState<number>();
  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (!member)
    return <Notice action={<LoginLink />}>로그인해야 볼 수 있어요.</Notice>;
  if (!data) {
    if (error?.code === "FORBIDDEN")
      return <Notice>운영자와 시험용 기업 계정만 쓸 수 있어요.</Notice>;
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  const { trial } = data;
  const shown =
    trial?.broadcastId &&
    trial.id !== closed &&
    (trial.step === "LIVE" || trial.step === "ENDED");
  if (!shown) return <Setup data={data} />;
  return (
    // 위의 줄만큼 영상이 낮아져야 상품과 제목까지 한 화면에 들어온다.
    <div
      className="flex h-full flex-col"
      style={{ "--above": "4rem" } as CSSProperties}
    >
      <Bar
        data={data}
        trial={trial}
        readAt={dataUpdatedAt}
        onClose={() => close(trial.id)}
      />
      <div className="min-h-0 flex-1">
        <BroadcastPage
          key={trial.broadcastId}
          id={trial.broadcastId!}
          trialId={trial.id}
        />
      </div>
    </div>
  );
}

/** 오늘 쓴 돈. 한 번에 얼마가 나가는지 보면서 누르게 한다. */
function Spent({ data: { spentUsd, limitUsd } }: { data: Trials }) {
  if (spentUsd === null || !limitUsd) return null;
  return (
    <span className="tabular-nums">
      오늘 쓴 돈 <b>{dollars(spentUsd)}</b> / 하루 {dollars(limitUsd)}
    </span>
  );
}

function useTrial() {
  const queries = useQueryClient();
  const keep = {
    networkMode: "always" as const,
    onSuccess: (next: Trials) =>
      queries.setQueryData(trialsQuery.queryKey, next),
    // 그사이 끝났거나 다른 사람이 먼저 눌렀으면 지금 어떤지 바로 보인다.
    onError: () =>
      void queries.invalidateQueries({ queryKey: trialsQuery.queryKey }),
  };
  const start = useMutation<Trials, ApiError, number[]>({
    mutationFn: startTrial,
    ...keep,
  });
  const stop = useMutation<Trials, ApiError, number>({
    mutationFn: stopTrial,
    ...keep,
  });
  return { start, stop };
}

/** 방송 위의 한 줄. 남은 시간, 쓴 돈, 멈추기. */
function Bar({
  data,
  trial,
  readAt,
  onClose,
}: {
  data: Trials;
  trial: Trial;
  readAt: number;
  onClose: () => void;
}) {
  const now = useNow();
  const { stop } = useTrial();
  const live = trial.step === "LIVE";
  const left = Math.max(0, (trial.leftMs ?? 0) - Math.max(0, now - readAt));
  return (
    <div className="flex h-16 shrink-0 items-center gap-3 border-b border-gray-200 bg-white px-3 text-body-14 break-keep sm:px-4">
      <p className="grid min-w-0 flex-1 gap-x-4 sm:flex sm:items-baseline">
        <b className="truncate text-body-15 sm:text-title-16">
          {live ? (
            <>
              시험 방송 중 ·{" "}
              <span role="timer" className="tabular-nums">
                {elapsed(left)}
              </span>{" "}
              남음
            </>
          ) : (
            ENDED[trial.endReason ?? "DONE"]
          )}
        </b>
        {stop.error ? (
          <span role="alert" className="truncate text-caption-13 text-danger">
            {stop.error.message}
          </span>
        ) : (
          <span className="truncate text-caption-13 text-gray-500">
            <Spent data={data} />
            {data.fakeVoice && " · 목소리는 가짜예요"}
          </span>
        )}
      </p>
      {live ? (
        <Button
          tone="danger"
          className="shrink-0"
          disabled={stop.isPending}
          onClick={() => stop.mutate(trial.id)}
        >
          {stop.isPending ? "멈추는 중" : "멈추기"}
        </Button>
      ) : (
        <Button className="shrink-0" onClick={onClose}>
          다시 시험하기
        </Button>
      )}
    </div>
  );
}

function Setup({ data }: { data: Trials }) {
  const { trial, products, blocked, busyMinutes } = data;
  const { start, stop } = useTrial();
  const [chosen, choose] = useState<number[]>();
  const picked = (chosen ?? products.slice(0, 2).map(({ id }) => id)).filter(
    (id) => products.some((product) => product.id === id),
  );
  const preparing = trial && trial.step !== "ENDED" ? trial : undefined;
  const reason =
    busyMinutes !== null
      ? `다른 사람이 시험하고 있어요. 늦어도 ${busyMinutes}분 뒤에 끝나요.`
      : blocked && BLOCKED[blocked];
  return (
    <div className="mx-auto grid max-w-160 gap-6 px-4 py-6 break-keep md:py-10">
      <div>
        <PageTitle>시험 시나리오</PageTitle>
        <p className="text-body-15 text-pretty text-gray-500">
          누르면 AI가 대본을 쓰고, 그 대본으로 바로 방송을 켜요. 5분이 지나면
          저절로 끝나고, 손님에게는 보이지 않아요.
        </p>
      </div>
      {preparing ? (
        <Preparing
          step={preparing.step}
          stopping={stop.isPending}
          onStop={() => stop.mutate(preparing.id)}
        />
      ) : (
        <>
          {trial?.endReason && (
            <p
              role="status"
              className="rounded-xl bg-gray-50 px-4 py-3 text-body-15 font-semibold"
            >
              {ENDED[trial.endReason]}
            </p>
          )}
          {products.length > 0 && (
            <fieldset className="min-w-0">
              <legend className="mb-3 text-title-16 font-bold">
                소개할 상품{" "}
                <span className="text-body-14 font-semibold text-gray-500">
                  {MOST}개까지
                </span>
              </legend>
              <ul className="grid gap-2 sm:grid-cols-2">
                {products.map(({ id, name, imageUrl, price }) => (
                  <li key={id}>
                    <label className="flex min-h-16 cursor-pointer items-center gap-3 rounded-xl border border-gray-200 px-3 py-2 has-checked:border-brand-600 has-checked:bg-brand-50 has-focus-visible:outline-2 has-focus-visible:outline-(--focus) has-disabled:cursor-not-allowed has-disabled:opacity-60">
                      <input
                        type="checkbox"
                        className="size-5 shrink-0 accent-brand-600 outline-none"
                        checked={picked.includes(id)}
                        disabled={picked.length >= MOST && !picked.includes(id)}
                        onChange={({ target }) =>
                          choose(
                            target.checked
                              ? [...picked, id]
                              : picked.filter((each) => each !== id),
                          )
                        }
                      />
                      <BroadcastThumbnail
                        image={imageUrl}
                        className="size-12 shrink-0 rounded-lg"
                      />
                      <span className="grid min-w-0">
                        <span className="truncate text-body-15 font-semibold">
                          {name}
                        </span>
                        <span className="text-body-14 text-gray-500 tabular-nums">
                          {won(price)}
                        </span>
                      </span>
                    </label>
                  </li>
                ))}
              </ul>
            </fieldset>
          )}
          <div className="grid gap-3">
            <Button
              className="min-h-14 text-title-16!"
              disabled={!!reason || !picked.length || start.isPending}
              onClick={() => start.mutate(picked)}
            >
              {start.isPending ? "켜는 중" : "시험 시나리오 시작"}
            </Button>
            {(reason || start.error) && (
              <p
                role="alert"
                className="text-body-14 font-semibold text-danger"
              >
                {reason || start.error?.message}
              </p>
            )}
            <p className="text-body-14 text-gray-500">
              <Spent data={data} />
              {data.fakeVoice && " · 이 서버의 목소리는 가짜예요"}
            </p>
            {!reason && (
              <p className="text-body-14 text-gray-500">
                진짜 AI를 불러서 누를 때마다 돈이 나가요.
              </p>
            )}
          </div>
        </>
      )}
      {stop.error && (
        <p role="alert" className="text-body-14 font-semibold text-danger">
          {stop.error.message}
        </p>
      )}
    </div>
  );
}

/** 켜지기 전. 지금 무엇을 하는지와 얼마나 지났는지 보인다. */
function Preparing({
  step,
  stopping,
  onStop,
}: {
  step: TrialStep;
  stopping: boolean;
  onStop: () => void;
}) {
  const now = useNow();
  const [since] = useState(Date.now);
  const at = STEPS.findIndex(([name]) => name === step);
  return (
    <section
      aria-label="준비"
      className="grid gap-5 rounded-2xl bg-gray-50 px-5 py-6"
    >
      <ol className="grid gap-4">
        {STEPS.map(([name, label], index) => (
          <li
            key={name}
            aria-current={index === at ? "step" : undefined}
            className={`flex items-center gap-3 text-title-16 ${index === at ? "font-extrabold" : "font-semibold text-gray-500"}`}
          >
            <span
              aria-hidden
              className={`grid size-7 shrink-0 place-items-center rounded-full text-caption-13 tabular-nums ${index === at ? "border-3 border-gray-200 border-t-brand-600 motion-safe:animate-spin" : index < at ? "bg-brand-600 text-white" : "bg-gray-200"}`}
            >
              {index === at ? "" : index < at ? "✓" : index + 1}
            </span>
            {index < at ? label.replace(" 중", " 끝") : label}
            {index === at && (
              <span className="ml-auto text-body-14 font-semibold text-gray-500 tabular-nums">
                {elapsed(Math.max(0, now - since))} 지남
              </span>
            )}
          </li>
        ))}
      </ol>
      <p className="text-body-14 text-gray-500">
        대본은 몇 분 걸릴 수 있어요. 다 되면 여기서 바로 방송이 열려요.
      </p>
      <Button tone="danger" disabled={stopping} onClick={onStop}>
        {stopping ? "멈추는 중" : "멈추기"}
      </Button>
    </section>
  );
}
