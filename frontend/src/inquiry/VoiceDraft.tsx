import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { ApiError } from "../api/client";
import { voiceDraft } from "../api/inquiries";
import { inquiryVoiceQuery, noticeLost } from "../api/queries";
import { Button } from "../ui/parts";
import { recordAnswer } from "./recordAnswer";

type Clip =
  | { state: "idle" | "ready" | "permission" | "sending" }
  | { state: "recording"; stop: () => void }
  | { state: "recorded"; pcm: Blob }
  | { state: "review"; draft: string }
  | { state: "error"; message: string };

type VoiceProps = {
  actions: ReactNode;
  seller: number;
  inquiry: number;
  apply: (draft: string) => void;
  written: boolean;
};

export function VoiceDraft({
  seller,
  inquiry,
  apply,
  written,
  actions,
}: VoiceProps) {
  const availability = useQuery(inquiryVoiceQuery(seller, inquiry));
  if (!availability.data?.enabled || availability.isError) return actions;
  return (
    <Recorder
      inquiry={inquiry}
      seller={seller}
      written={written}
      apply={apply}
      actions={actions}
      check={async () => {
        const result = await availability.refetch();
        return !result.isError && !!result.data?.enabled;
      }}
    />
  );
}

function Recorder({
  inquiry,
  seller,
  apply,
  written,
  actions,
  check,
}: VoiceProps & { check: () => Promise<boolean> }) {
  const queries = useQueryClient();
  const [clip, setClip] = useState<Clip>({ state: "idle" });
  const [seconds, tick] = useState(0);
  const operation = useRef<AbortController | null>(null);
  function cancel() {
    operation.current?.abort();
    operation.current = null;
    setClip({ state: "idle" });
  }
  useEffect(() => {
    const hide = () => {
      if (document.hidden) cancel();
    };
    document.addEventListener("visibilitychange", hide);
    window.addEventListener("pagehide", cancel);
    return () => {
      document.removeEventListener("visibilitychange", hide);
      window.removeEventListener("pagehide", cancel);
      operation.current?.abort();
    };
  }, []);

  async function record() {
    if (operation.current) return;
    const controller = new AbortController();
    operation.current = controller;
    setClip({ state: "permission" });
    tick(0);
    try {
      if (!(await check()) || controller.signal.aborted) return;
      const pcm = await recordAnswer(
        controller.signal,
        (stop) => setClip({ state: "recording", stop }),
        tick,
      );
      if (!controller.signal.aborted) setClip({ state: "recorded", pcm });
    } catch {
      if (!controller.signal.aborted)
        setClip({
          state: "error",
          message:
            "녹음하지 못했어요. 마이크 권한을 확인하거나 답변을 직접 입력해 주세요.",
        });
    } finally {
      if (operation.current === controller) operation.current = null;
    }
  }
  async function summarize(pcm: Blob) {
    if (operation.current) return;
    const controller = new AbortController();
    operation.current = controller;
    setClip({ state: "sending" });
    // 계정 확인과 방송 상태 재확인도 최대 처리 시간에 포함한다.
    const timer = window.setTimeout(() => {
      if (operation.current !== controller || controller.signal.aborted) return;
      controller.abort();
      operation.current = null;
      setClip({
        state: "error",
        message: "정리 시간이 지났어요. 직접 입력하거나 다시 녹음해 주세요.",
      });
    }, 45000);
    controller.signal.addEventListener(
      "abort",
      () => window.clearTimeout(timer),
      { once: true },
    );
    try {
      const { draft } = await noticeLost(
        queries,
        voiceDraft(seller, inquiry, pcm, controller.signal),
      );
      if (
        !controller.signal.aborted &&
        (await check()) &&
        !controller.signal.aborted
      )
        setClip({ state: "review", draft });
    } catch (error) {
      if (!controller.signal.aborted)
        setClip({
          state: "error",
          message:
            error instanceof ApiError
              ? error.message
              : "정리하지 못했어요. 답변을 직접 입력해 주세요.",
        });
    } finally {
      window.clearTimeout(timer);
      if (operation.current === controller) operation.current = null;
    }
  }
  if (clip.state === "idle")
    return (
      <>
        <Button
          tone="plain"
          className="mr-auto gap-2 px-3!"
          onClick={() => setClip({ state: "ready" })}
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            className="size-5"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.8"
            strokeLinecap="round"
          >
            <rect x="9" y="3" width="6" height="12" rx="3" />
            <path d="M5 11a7 7 0 0 0 14 0M12 18v3M9 21h6" />
          </svg>
          음성 답변
        </Button>
        {actions}
      </>
    );
  const idle = clip.state === "ready" || clip.state === "error";
  return (
    <section
      className="grid w-full min-w-0 gap-3 rounded-xl bg-gray-100 p-4 text-body-14 break-keep"
      aria-label="음성으로 답변 작성"
    >
      {idle && (
        <>
          <p>최대 30초까지 녹음해요. 녹음은 저장하지 않아요.</p>
          <p className="text-gray-500">
            방송 마이크가 켜져 있으면 시청자에게도 들려요. 개인정보는 말하지
            마세요.
          </p>
        </>
      )}
      {clip.state === "error" && (
        <p role="alert" className="font-bold">
          {clip.message}
        </p>
      )}
      {clip.state === "permission" && (
        <p role="status">마이크 사용 권한을 확인하고 있어요.</p>
      )}
      {clip.state === "recording" && (
        <p className="font-bold tabular-nums">녹음 중 · {seconds}초 / 30초</p>
      )}
      {clip.state === "recorded" && (
        <p role="status">
          녹음을 마쳤어요. AI로 정리하면 녹음을 서버에 전송해요.
        </p>
      )}
      {clip.state === "sending" && (
        <p role="status">답변을 정리하고 있어요. 최대 45초 걸려요.</p>
      )}
      {clip.state === "review" && (
        <div role="status">
          <h3 className="font-bold">AI가 정리한 초안</h3>
          <p className="my-2 text-body-15 whitespace-pre-wrap wrap-anywhere">
            {clip.draft}
          </p>
          <p className="text-gray-500">
            수량과 조건이 맞는지 확인해 주세요. 적용한 뒤에도 고칠 수 있어요.
          </p>
        </div>
      )}
      <div className="flex flex-wrap justify-end gap-2">
        <Button tone="plain" onClick={cancel}>
          {idle
            ? "직접 입력"
            : clip.state === "review"
              ? "초안 버리기"
              : clip.state === "recorded"
                ? "녹음 버리기"
                : clip.state === "sending"
                  ? "정리 취소"
                  : "녹음 취소"}
        </Button>
        {idle && <Button onClick={record}>녹음 시작</Button>}
        {clip.state === "recording" && (
          <Button onClick={clip.stop}>녹음 마치기</Button>
        )}
        {clip.state === "recorded" && (
          <Button onClick={() => summarize(clip.pcm)}>AI로 정리하기</Button>
        )}
        {clip.state === "review" && (
          <Button
            onClick={() => {
              apply(clip.draft);
              cancel();
            }}
          >
            {written ? "작성한 글을 초안으로 교체" : "초안 적용하기"}
          </Button>
        )}
      </div>
    </section>
  );
}
