import { useMutation, useQuery } from "@tanstack/react-query";
import { useEffect, useEffectEvent, useRef, useState } from "react";
import {
  endBroadcast,
  introduceProduct,
  startBroadcast,
} from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import {
  isLoopback,
  openLocalViewer,
  type StageProduct,
  stopLocalViewer,
} from "../broadcast/localPresentation";
import { useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { Button } from "../ui/parts";
import { EndButton } from "./EndButton";
import { LeaveGuard } from "./LeaveGuard";
import { usePast } from "./usePast";
import { useSender } from "./useSender";

type Props = {
  id: number;
  productId: number;
  product?: StageProduct;
  stream: MediaStream;
  onPlay: () => void;
  onHalt: () => void;
  onExit: (ended: boolean) => void;
};

/** 승인하고 예약한 방송 한 건. 합성 영상과 음성 트랙은 상위 화면이 관리한다. */
export function PresenterBroadcast({
  id,
  productId,
  product,
  stream,
  onPlay,
  onHalt,
  onExit,
}: Props) {
  const news = useLive(id);
  const query = broadcastQuery(id);
  const [openedAt] = useState(Date.now);
  const detail = useQuery(query);
  const { refetch } = detail;
  const data =
    detail.isFetchedAfterMount && detail.dataUpdatedAt >= openedAt
      ? detail.data
      : undefined;
  const sameBooking =
    data?.aiHosted &&
    data.id === id &&
    data.products.length === 1 &&
    data.products[0].id === productId;
  const unread = detail.isFetchedAfterMount && !sameBooking;
  useReadAgain(news, query.queryKey);
  const [started, setStarted] = useState(false);
  const [finished, setFinished] = useState(false);
  const [introduced, setIntroduced] = useState(false);
  const [canCancel, setCanCancel] = useState(true);
  const halted = useRef(false);
  const played = useRef(false);
  const exited = useRef(false);
  useNews(news, "BROADCAST_ENDED", () => setFinished(true));
  useNews(news, "BROADCAST_STARTED", () => {
    setStarted(true);
    void refetch();
  });
  const live = started || data?.status === "LIVE";
  const ended = finished || data?.status === "ENDED";
  // 송출이 잠시 끊겨도 서버에는 이미 시작 요청이 도착했을 수 있다. 답을 확인한 뒤에만 다시 누른다.
  const {
    mutate: advance,
    isPending,
    error,
    reset,
  } = useMutation({
    networkMode: "always",
    onMutate: (step) => {
      if (step === "start") setCanCancel(false);
    },
    mutationFn: async (step: "start" | "introduce") => {
      if (step === "start") await startBroadcast(id);
      else await introduceProduct(id, productId);
    },
    onSuccess: (_, step) => {
      if (step === "start") setStarted(true);
      else setIntroduced(true);
    },
    onSettled: async (_, failure, step) => {
      const latest = await refetch();
      // 시작 응답만 유실됐을 수 있다. 서버가 시작 전이라고 확인했을 때만 취소를 허용한다.
      if (
        failure &&
        step === "start" &&
        latest.isSuccess &&
        !latest.isFetching
      ) {
        if (latest.data.status === "SCHEDULED") setCanCancel(true);
        if (latest.data.status === "LIVE") setStarted(true);
      }
    },
  });
  const end = useMutation({
    networkMode: "always",
    mutationFn: () => endBroadcast(id),
    onSuccess: () => setFinished(true),
    onError: () => {
      void refetch();
    },
  });
  // 사람 방송과 마찬가지로 서버가 종료 시각을 1분 넘겨도 응답하지 않으면 송출부터 멈춘다.
  const late = usePast(data?.endsAt ? Date.parse(data.endsAt) + 60_000 : null);
  // 다른 창에서 먼저 시작한 방송에는 여기서 송출을 연결하지 않는다.
  const otherTab = live && canCancel;
  const [sendError, setSendError] = useState<string>();
  const [attempt, setAttempt] = useState(0);
  const [sending, resume] = useSender({
    id,
    stream,
    wanted:
      !!sameBooking &&
      !otherTab &&
      !ended &&
      !late &&
      !sendError &&
      (live || !error),
    live,
    changingCamera: false,
    silent: data?.sound.off ?? false,
    attempt,
    onVideo: (joined) => {
      if (joined && live) void refetch();
    },
    onStartError: setSendError,
  });
  const blocked = sending.state === "on" && sending.soundBlocked;
  const local =
    live &&
    introduced &&
    !ended &&
    !late &&
    sending.state === "none" &&
    isLoopback(location.hostname);
  const [popupBlocked, setPopupBlocked] = useState(false);
  useEffect(() => {
    if (local) return () => stopLocalViewer(stream);
  }, [local, stream]);
  const ready =
    !!sameBooking &&
    !otherTab &&
    !ended &&
    !late &&
    !error &&
    !sendError &&
    !end.isPending &&
    !blocked &&
    (sending.state === "on" || sending.state === "none");
  const play = useEffectEvent(onPlay);
  const halt = useEffectEvent(onHalt);
  const exit = useEffectEvent(onExit);

  useEffect(() => {
    if (exited.current) return;
    if (ended) {
      exited.current = true;
      exit(true);
    } else if (late && !halted.current) {
      halted.current = true;
      halt();
    }
  }, [ended, late]);

  useEffect(() => {
    if (sending.state === "failed" || late) void refetch();
  }, [sending.state, late, refetch]);

  // 송출을 먼저 연결한다. 같은 방송과 상품으로 다시 요청하면 서버는 처음 시작한 시각을 돌려준다.
  useEffect(() => {
    if (!ready || isPending || played.current) return;
    if (introduced) {
      played.current = true;
      play();
      return;
    }
    advance(live ? "introduce" : "start");
  }, [ready, live, introduced, advance, isPending]);

  const problem =
    (unread
      ? "예약과 상품을 확인하지 못했어요. 내 방송에서 다시 열어 주세요."
      : otherTab
        ? "다른 창에서 이미 방송을 시작했어요."
        : undefined) ??
    sendError ??
    end.error?.message ??
    error?.message ??
    (sending.state === "failed" ? sending.message : undefined);
  const status = late
    ? "최대 방송 시간이 지나 송출을 멈췄어요."
    : blocked
      ? "소리 보내기를 눌러 주세요."
      : !ready
        ? "송출을 연결하고 있어요."
        : !introduced
          ? "방송과 상품 소개를 준비하고 있어요."
          : sending.state === "none"
            ? "이 PC에서만 영상을 시연 중이에요."
            : "영상과 소리를 보내고 있어요.";

  return (
    <div className="flex flex-wrap items-center gap-3">
      {!ended && (live || ready || isPending || !canCancel) && (
        <LeaveGuard id={id} ai />
      )}
      <div className="min-w-36 flex-1 text-body-14 break-keep">
        {problem ? (
          <p role="alert" className="text-danger">
            {problem}
          </p>
        ) : (
          <p role="status">{status}</p>
        )}
        {news.connection === "lost" && (
          <p className="text-warning">실시간 소식을 다시 연결하고 있어요.</p>
        )}
        {local && popupBlocked && (
          <p role="alert" className="text-danger">
            새 창을 열지 못했어요. 팝업을 허용하고 다시 눌러 주세요.
          </p>
        )}
      </div>
      {local && (
        <Button
          tone="plain"
          onClick={() => setPopupBlocked(!openLocalViewer(id, stream, product))}
        >
          시청자 화면 열기
        </Button>
      )}
      {blocked && <Button onClick={resume}>소리 보내기</Button>}
      {!late && (error || sendError || sending.state === "failed") && (
        <Button
          tone="plain"
          disabled={end.isPending || isPending}
          onClick={() => {
            reset();
            if (sending.state === "failed") setAttempt((n) => n + 1);
            setSendError(undefined);
          }}
        >
          다시 시도
        </Button>
      )}
      {ended || unread ? null : live ? (
        <EndButton
          id={id}
          startedAt={data?.startedAt ?? null}
          busy={end.isPending}
          onEnd={() => end.mutate()}
        />
      ) : (
        canCancel &&
        !ready &&
        !isPending && (
          <Button tone="plain" onClick={() => onExit(false)}>
            시작 취소
          </Button>
        )
      )}
    </div>
  );
}
