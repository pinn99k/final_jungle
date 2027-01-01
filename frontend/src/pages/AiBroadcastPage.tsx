import {
  type FormEvent,
  type ReactNode,
  useCallback,
  useRef,
  useState,
} from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import {
  type AiBroadcast,
  type Analysis,
  answerAi,
  approveScript,
  cancelAiBroadcast,
  changeStory,
  retryScript,
} from "../api/aiBroadcasts";
import { endBroadcast } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import {
  broadcastQuery,
  aiAvailabilityQuery,
  aiBroadcastQuery,
  myBroadcastsQuery,
} from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { EndButton } from "../studio/EndButton";
import { isMissed } from "../studio/lookAgain";
import { QuestionForm } from "../studio/QuestionForm";
import { ScriptReview } from "../studio/ScriptReview";
import { earliestStart, leadText, useNow } from "../studio/startTime";
import { ConfirmButton } from "../ui/ConfirmButton";
import { Field, FieldError } from "../ui/Field";
import { fromKoreanInput, koreanTime, toKoreanInput } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, LinkButton, Missing, Notice, PageTitle } from "../ui/parts";

/** AI에게 맡긴 방송 하나. 빈칸을 채우고, 대본을 확인하고 승인한다(R-1004). */
export function AiBroadcastPage({ id }: { id: number }) {
  return (
    <CompanyOnly>
      <div className="mx-auto max-w-160">
        <Entrusted id={id} />
      </div>
    </CompanyOnly>
  );
}

function Entrusted({ id }: { id: number }) {
  const queries = useQueryClient();
  const { data, error, refetch, dataUpdatedAt } = useQuery(
    aiBroadcastQuery(id),
  );
  if (!data) {
    if (error?.code === "NOT_FOUND") return <Missing>없는 방송이에요.</Missing>;
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }

  const save = (next: AiBroadcast) => {
    queries.setQueryData(aiBroadcastQuery(id).queryKey, next);
    queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
  };

  if (data.status !== "SCHEDULED") {
    return <Started broadcast={data} onEnd={() => refetch()} />;
  }
  return (
    <>
      <Waiting
        broadcast={data}
        missed={isMissed(data, dataUpdatedAt)}
        onSave={save}
      />
      <Cancel id={id} onLate={() => refetch()} />
    </>
  );
}

/** 켜지기 전까지. AI가 읽고, 묻고, 쓰고, 기업이 확인한다. */
function Waiting({
  broadcast: data,
  missed,
  onSave,
}: {
  broadcast: AiBroadcast;
  missed: boolean;
  onSave: (next: AiBroadcast) => void;
}) {
  switch (data.step) {
    case "READING":
      return (
        <Working broadcast={data}>
          AI가 상품을 읽고 요즘 무엇이 팔리는지 보고 있어요.
        </Working>
      );
    case "ASKING":
      return <Asking broadcast={data} onSave={onSave} />;
    case "WRITING":
      return <Working broadcast={data}>AI가 대본을 쓰고 있어요.</Working>;
    default:
      return <Review broadcast={data} missed={missed} onSave={onSave} />;
  }
}

/** 새로 물을 것이 없어도, 전에 적은 답이 있으면 대본을 쓰기 전에 한 번 보여 준다. */
function Asking({
  broadcast: { id, questions, products },
  onSave,
}: {
  broadcast: AiBroadcast;
  onSave: (next: AiBroadcast) => void;
}) {
  if (!questions) return null;
  const asked = questions.filter(({ savedAt }) => !savedAt).length;
  return (
    <>
      <PageTitle>
        {asked > 0 ? `AI가 물어볼 것 ${asked}개` : "AI가 더 물어볼 것은 없어요"}
      </PageTitle>
      {asked > 0 && (
        <p className="-mt-3 mb-4 text-body-15 break-keep text-gray-500">
          손님이 자주 묻는데 상품 정보에 없는 것이에요. 비워 두면 방송에서
          지어내지 않고 모른다고 말해요.
        </p>
      )}
      <QuestionForm
        questions={questions}
        products={products}
        onSubmit={(answers) => answerAi(id, answers).then(onSave)}
      />
    </>
  );
}

/** AI가 일하는 동안. 기다리지 않고 나가도 된다. */
function Working({
  broadcast: { title, late },
  children,
}: {
  broadcast: AiBroadcast;
  children: ReactNode;
}) {
  return (
    <>
      <PageTitle>{title}</PageTitle>
      <Notice action={<LinkButton to="/studio">내 방송으로</LinkButton>}>
        {late
          ? "대본이 늦어지고 있어요. AI에게 다시 맡겼고, 계속 안 되면 상품 정보로 만든 기본 대본을 드려요."
          : children}{" "}
        이 화면을 나가도 계속해요.
      </Notice>
    </>
  );
}

function Review({
  broadcast,
  missed,
  onSave,
}: {
  broadcast: AiBroadcast;
  missed: boolean;
  onSave: (next: AiBroadcast) => void;
}) {
  const { id, step, startsAt, script, products } = broadcast;
  const approved = step === "APPROVED";
  const [editing, setEditing] = useState(0);
  const countEditing = useCallback(
    (change: 1 | -1) => setEditing((count) => count + change),
    [],
  );
  if (!script) return null;
  return (
    <>
      <PageTitle>대본 확인</PageTitle>
      <p className="-mt-3 mb-4 text-body-15 break-keep text-gray-500">
        {missed
          ? `${koreanTime(startsAt)}에 방송을 켜지 못했어요. 아래에서 시작 시각을 다시 골라 주세요.`
          : approved
            ? `승인했어요. ${koreanTime(startsAt)}에 AI가 방송을 시작해요.`
            : "소개할 순서대로 언제 무슨 이야기를 할지예요. 문장은 방송 중에 AI가 상황을 보고 만들어요."}
      </p>
      {script.basic && !approved && <Basic id={id} onSave={onSave} />}
      <Reasons analysis={script.analysis} />
      <ScriptReview
        stories={script.stories}
        products={products}
        order={script.analysis.order}
        readOnly={approved}
        onBusy={countEditing}
        onChange={(storyId, change) =>
          changeStory(id, storyId, change).then(onSave)
        }
      />
      <Approval broadcast={broadcast} editing={editing > 0} onSave={onSave} />
    </>
  );
}

/** AI가 답하지 않아 기본 대본을 받았을 때. */
function Basic({
  id,
  onSave,
}: {
  id: number;
  onSave: (next: AiBroadcast) => void;
}) {
  const retry = useMutation<AiBroadcast, ApiError>({
    mutationFn: () => retryScript(id),
    networkMode: "always",
    onSuccess: onSave,
  });
  return (
    <section className="mb-5 rounded-xl border border-gray-200 p-4 break-keep">
      <h2 className="text-body-15 font-bold">
        AI가 답하지 않아 기본 대본을 준비했어요
      </h2>
      <p className="mt-1 mb-3 text-body-15 text-gray-500">
        상품 정보와 채워 주신 답만 넣었어요. 금액이 든 답은 넣지 않아요. 이대로
        승인해도 되고, AI에게 다시 쓰게 해도 돼요. 다시 쓰면 고친 말은 사라져요.
      </p>
      <Button
        tone="plain"
        disabled={retry.isPending}
        onClick={() => retry.mutate()}
      >
        {retry.isPending ? "보내는 중" : "AI에게 다시 쓰게 하기"}
      </Button>
      {retry.error && <FieldError>{retry.error.message}</FieldError>}
    </section>
  );
}

/** AI가 무엇을 보고 이렇게 썼는지. */
function Reasons({ analysis: { now, plan, worries } }: { analysis: Analysis }) {
  return (
    <section className="mb-5 rounded-xl bg-brand-50 p-4 break-keep wrap-anywhere">
      {now.length > 0 && (
        <>
          <h2 className="text-body-15 font-bold">요즘 이래요</h2>
          <ul className="mt-2 mb-4 grid gap-2">
            {now.map(({ say, source, url }) => (
              <li key={say}>
                <p className="text-body-15">{say}</p>
                <p className="text-caption-13 text-brand-600">
                  {url ? (
                    <a
                      href={url}
                      target="_blank"
                      rel="noreferrer"
                      className="underline"
                    >
                      {source}
                    </a>
                  ) : (
                    source
                  )}
                </p>
              </li>
            ))}
          </ul>
        </>
      )}
      <h2 className="text-body-15 font-bold">이렇게 할게요</h2>
      <p className="mt-1 text-body-15">{plan}</p>
      {worries.length > 0 && (
        <>
          <h2 className="mt-4 text-body-15 font-bold">손님이 망설일 것</h2>
          <p className="mt-1 text-body-15">{worries.join(", ")}</p>
        </>
      )}
    </section>
  );
}

/** 승인한 뒤에는 시작 시각만 바꾼다. */
function Approval({
  broadcast: { id, step, startsAt, startsFrom },
  editing,
  onSave,
}: {
  broadcast: AiBroadcast;
  /** 고치고 저장하지 않은 이야기가 있다. 승인하면 고친 말이 빠진 채 굳는다. */
  editing: boolean;
  onSave: (next: AiBroadcast) => void;
}) {
  const now = useNow();
  const { data: ai } = useQuery(aiAvailabilityQuery);
  const chosen = toKoreanInput(new Date(startsAt));
  const [at, setAt] = useState(chosen);
  const approve = useMutation<AiBroadcast, ApiError, string>({
    mutationFn: (time) => approveScript(id, time),
    networkMode: "always",
    onSuccess: onSave,
  });
  const approved = step === "APPROVED";
  const same = at === chosen;
  const passed = same && Date.parse(startsAt) <= now;
  const waiting = now < Date.parse(startsFrom);
  // 칸은 분까지만 고른다. 지금의 분은 보내면 이미 지난 때라 다음 분부터 고르게 한다.
  const earliest = waiting
    ? toKoreanInput(new Date(startsFrom))
    : earliestStart(now, 1);
  const early = at < earliest;
  // 정해 둔 시각을 그대로 두면 1분이 안 남았어도 승인할 수 있다.
  const kept = same && !passed;
  const tooSoon = early && !kept;

  const form = useRef<HTMLFormElement>(null);

  const save = () => {
    // 대화 상자의 버튼으로 와도 시각을 비웠는지 본다.
    if (form.current?.reportValidity()) {
      approve.mutate(same ? startsAt : fromKoreanInput(at));
    }
  };
  const submit = (event: FormEvent) => {
    event.preventDefault();
    // 시각 칸에서 엔터만 눌러도 여기로 온다. 승인은 되돌릴 수 없어 버튼으로 한 번 더 묻는다.
    if (approved) save();
  };
  return (
    <form ref={form} onSubmit={submit} className="mt-6 grid gap-3">
      <Field
        label="시작 시각"
        hint={`이 시각에 AI가 방송을 시작해요.${ai && waiting ? ` 맡기고 ${leadText(ai.leadMinutes)} 뒤인 ${koreanTime(startsFrom)}부터 고를 수 있어요.` : ""}`}
      >
        <input
          type="datetime-local"
          required
          // 적는 동안 min이 바뀌면 크롬이 적던 숫자를 지운다. 하루가 지난 뒤의 지난 시각은 아래 버튼과 서버가 막는다.
          min={toKoreanInput(new Date(startsFrom))}
          value={at}
          onChange={(event) => setAt(event.target.value)}
          className={INPUT}
        />
      </Field>
      {approved ? (
        <Button
          type="submit"
          disabled={approve.isPending || same}
          className="min-h-14"
        >
          {approve.isPending ? "보내는 중" : "시작 시각 바꾸기"}
        </Button>
      ) : (
        <ConfirmButton
          isBusy={approve.isPending}
          busyLabel="보내는 중"
          disabled={editing || tooSoon}
          title="이 대본으로 승인할까요?"
          about="승인하면 대본을 고칠 수 없어요. 시작 시각은 켜지기 전까지 바꿀 수 있어요."
          cancel="더 볼게요"
          confirm="승인하기"
          onConfirm={save}
        >
          승인하기
        </ConfirmButton>
      )}
      {approve.error && <FieldError>{approve.error.message}</FieldError>}
      {!approved && (
        <p className="text-center text-caption-13 text-gray-500">
          {editing
            ? "고치던 이야기를 저장하거나 그대로 둔 뒤에 승인해 주세요."
            : tooSoon
              ? `${passed ? "시작 시각이 지났어요. " : ""}${koreanTime(fromKoreanInput(earliest))}부터 다시 골라 주세요.`
              : "승인하지 않으면 방송이 켜지지 않아요."}
        </p>
      )}
    </form>
  );
}

/** 켜지기 전까지만 취소한다. */
function Cancel({ id, onLate }: { id: number; onLate: () => void }) {
  const navigate = useNavigate();
  const queries = useQueryClient();
  const { data: ai } = useQuery(aiAvailabilityQuery);
  const leave = () => {
    queries.removeQueries({ queryKey: aiBroadcastQuery(id).queryKey });
    queries.invalidateQueries({ queryKey: myBroadcastsQuery.queryKey });
    navigate("/studio", { replace: true });
  };
  const cancel = useMutation<unknown, ApiError>({
    mutationFn: () => cancelAiBroadcast(id),
    networkMode: "always",
    onSuccess: leave,
    onError: ({ code }) => {
      // 답을 못 받고 다시 눌렀으면 앞에서 이미 취소됐다.
      if (code === "NOT_FOUND") leave();
      // 그사이 방송이 켜졌으면 끝내는 버튼이 있는 화면으로 바뀐다.
      if (code === "INVALID_STATE") onLate();
    },
  });
  return (
    <div className="mt-8 grid gap-3 border-t border-gray-200 pt-6">
      <ConfirmButton
        tone="plain"
        isBusy={cancel.isPending}
        busyLabel="취소하는 중"
        title="이 방송을 취소할까요?"
        about={`대본까지 지워져요. 되돌릴 수 없어요. 보내 주신 답은 남겨 두고 다음 방송에 써요.${ai ? ` 다시 맡기면 그때부터 ${leadText(ai.leadMinutes)}이 지나야 시작할 수 있어요.` : ""}`}
        cancel="그대로 두기"
        confirm="방송 취소하기"
        confirmTone="danger"
        onConfirm={() => cancel.mutate()}
      >
        방송 취소하기
      </ConfirmButton>
      {cancel.error && <FieldError>{cancel.error.message}</FieldError>}
    </div>
  );
}

/** 켜진 뒤. 기업은 언제든 끝낼 수 있다. */
function Started({
  broadcast: { id, title, status },
  onEnd,
}: {
  broadcast: AiBroadcast;
  onEnd: () => void;
}) {
  const { data } = useQuery(broadcastQuery(id));
  const end = useMutation<unknown, ApiError>({
    mutationFn: () => endBroadcast(id),
    networkMode: "always",
    onSuccess: onEnd,
  });
  const live = status === "LIVE";
  return (
    <>
      <PageTitle>{title}</PageTitle>
      <Notice
        action={
          <div className="flex flex-wrap justify-center gap-2">
            <LinkButton
              to={live ? `/broadcasts/${id}` : `/broadcasts/${id}/report`}
            >
              {live ? "방송 보기" : "리포트 보기"}
            </LinkButton>
            {live && (
              <EndButton
                id={id}
                startedAt={data?.startedAt ?? null}
                busy={end.isPending}
                onEnd={() => end.mutate()}
              />
            )}
          </div>
        }
      >
        {live ? "AI가 방송하고 있어요." : "끝난 방송이에요."}
      </Notice>
      {end.error && <FieldError>{end.error.message}</FieldError>}
    </>
  );
}
