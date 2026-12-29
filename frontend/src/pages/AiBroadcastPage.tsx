import { type FormEvent, type ReactNode, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  type AiBroadcast,
  type Analysis,
  answerAi,
  approveScript,
  changeStory,
  retryScript,
} from "../api/aiBroadcasts";
import { endBroadcast } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { aiBroadcastQuery, myBroadcastsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { EndButton } from "../studio/EndButton";
import { QuestionForm } from "../studio/QuestionForm";
import { ScriptReview } from "../studio/ScriptReview";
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
  const { data, error, refetch } = useQuery(aiBroadcastQuery(id));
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
  switch (data.step) {
    case "READING":
      return (
        <Working broadcast={data}>
          AI가 상품을 읽고 요즘 무엇이 팔리는지 보고 있어요.
        </Working>
      );
    case "ASKING":
      return (
        <>
          <PageTitle>AI가 물어볼 것 {data.questions?.length}개</PageTitle>
          <p className="-mt-3 mb-4 text-body-15 break-keep text-gray-500">
            손님이 자주 묻는데 상품 정보에 없는 것이에요. 비워 두면 방송에서
            지어내지 않고 모른다고 말해요.
          </p>
          <QuestionForm
            questions={data.questions ?? []}
            products={data.products}
            onSubmit={(answers) => answerAi(id, answers).then(save)}
          />
        </>
      );
    case "WRITING":
      return <Working broadcast={data}>AI가 대본을 쓰고 있어요.</Working>;
    default:
      return <Review broadcast={data} onSave={save} />;
  }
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
  onSave,
}: {
  broadcast: AiBroadcast;
  onSave: (next: AiBroadcast) => void;
}) {
  const { id, step, startsAt, script, products } = broadcast;
  const approved = step === "APPROVED";
  if (!script) return null;
  return (
    <>
      <PageTitle>대본 확인</PageTitle>
      <p className="-mt-3 mb-4 text-body-15 break-keep text-gray-500">
        {approved
          ? `승인했어요. ${koreanTime(startsAt)}에 AI가 방송을 시작해요.`
          : "언제 무슨 이야기를 할지예요. 문장은 방송 중에 AI가 상황을 보고 만들어요."}
      </p>
      {script.basic && !approved && <Basic id={id} onSave={onSave} />}
      <Reasons analysis={script.analysis} />
      <ScriptReview
        stories={script.stories}
        products={products}
        readOnly={approved}
        onChange={(storyId, change) =>
          changeStory(id, storyId, change).then(onSave)
        }
      />
      <Approval broadcast={broadcast} onSave={onSave} />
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
        상품 정보와 채워 주신 답만 넣었어요. 이대로 승인해도 되고, AI에게 다시
        쓰게 해도 돼요. 다시 쓰면 고친 말은 사라져요.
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
  broadcast: { id, step, startsAt },
  onSave,
}: {
  broadcast: AiBroadcast;
  onSave: (next: AiBroadcast) => void;
}) {
  const [now] = useState(() => toKoreanInput(new Date()));
  const [at, setAt] = useState(() => toKoreanInput(new Date(startsAt)));
  const approve = useMutation<AiBroadcast, ApiError, string>({
    mutationFn: (time) => approveScript(id, time),
    networkMode: "always",
    onSuccess: onSave,
  });
  const approved = step === "APPROVED";
  const same = at === toKoreanInput(new Date(startsAt));

  const submit = (event: FormEvent) => {
    event.preventDefault();
    approve.mutate(fromKoreanInput(at));
  };
  return (
    <form onSubmit={submit} className="mt-6 grid gap-3">
      <Field label="시작 시각" hint="이 시각에 AI가 방송을 시작해요.">
        <input
          type="datetime-local"
          required
          min={now}
          value={at}
          onChange={(event) => setAt(event.target.value)}
          className={INPUT}
        />
      </Field>
      <Button
        type="submit"
        disabled={approve.isPending || (approved && same)}
        className="min-h-14"
      >
        {approve.isPending
          ? "보내는 중"
          : approved
            ? "시작 시각 바꾸기"
            : "승인하기"}
      </Button>
      {approve.error && <FieldError>{approve.error.message}</FieldError>}
      {!approved && (
        <p className="text-center text-caption-13 text-gray-500">
          승인하지 않으면 방송이 켜지지 않아요.
        </p>
      )}
    </form>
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
              <EndButton busy={end.isPending} onEnd={() => end.mutate()} />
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
