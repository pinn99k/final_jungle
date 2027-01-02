import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  type ReactNode,
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import type { ApiError } from "../api/client";
import { useMember } from "../auth/member";
import {
  type BroadcastProduct,
  type BroadcastStatus,
  type EndReason,
  endBroadcast,
  startBroadcast,
} from "../api/broadcasts";
import {
  broadcastQuery,
  myBroadcastsQuery,
  speechListeningQuery,
} from "../api/queries";
import { StartCountdown } from "./StartCountdown";
import { useNow } from "../ui/useNow";
import { CameraTransition } from "./CameraTransition";
import { LoginLink } from "../auth/LoginLink";
import { ChatArea } from "../broadcast/ChatArea";
import { ViewerCountBadge } from "../broadcast/ViewerCount";
import { useViewerCount } from "../broadcast/useViewerCount";
import { NoticeBar } from "../broadcast/NoticeBar";
import presenter from "../broadcast/presenter.webp";
import { useCurrentProduct } from "../broadcast/useCurrentProduct";
import { useNotice } from "../broadcast/useNotice";
import { clock } from "../live/clock";
import { type Live, useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { StatusBadge } from "../ui/Badges";
import { elapsed, koreanTime, toKoreanInput } from "../ui/format";
import { CloseIcon, StudioIcon } from "../ui/icons";
import { Button, LinkButton } from "../ui/parts";
import { TimelineControls } from "./TimelineControls";
import { CameraControls } from "./CameraControls";
import { CompanyStage } from "./CompanyStage";
import { HostProducts } from "./HostProducts";
import { EndButton } from "./EndButton";
import { LeaveGuard } from "./LeaveGuard";
import { LiveMetricsRow } from "./LiveMetricsRow";
import { MicCheck } from "./MicCheck";
import { CurrentItem, NextProduct } from "./NextProduct";
import { NoticeForm } from "./NoticeForm";
import { RecordingNotice } from "./RecordingNotice";
import { SpeechWarningBox } from "./SpeechWarningBox";
import { useFullscreen } from "../broadcast/useFullscreen";
import { StageTools, type StageScreen } from "./StageTools";
import { Stage, STAGE_GRID } from "./Stage";
import {
  type LocalStatus,
  localAfterStartFailure,
  resolveUnknownStart,
  studioState,
  watchStartResult,
} from "./studioState";
import { type Camera, useCamera, useDevices } from "./useCamera";
import { type Introduce, useIntroduce } from "./useIntroduce";
import { usePast } from "./usePast";
import { type Sending, useSender } from "./useSender";
import { useSpeech } from "./useSpeech";
import { useSpeechWarnings } from "./useSpeechWarnings";

/** 저절로 끝나기 전에 마무리하라고 알리는 때. */
const WARN_MS = 10 * 60_000;
/**
 * 끝날 시각이 이만큼 지나도 방송이 끝나지 않으면 서버가 꺼진 것이다. 영상은 서버를 거치지 않고 IVS로 가서 요금이 계속
 * 나오므로 화면이 멈춘다. 서버가 살아 있으면 늘 서버가 먼저 끝낸다.
 */
const SERVER_LATE_MS = 60_000;

const SENDING: Record<Sending["state"], string> = {
  off: "영상을 준비하는 중",
  connecting: "영상 연결 중",
  on: "영상이 나가고 있어요",
  failed: "영상이 나가지 않아요",
  none: "시청자에게 영상이 보이지 않아요",
};

const END_MESSAGE: Record<EndReason, string> = {
  HOST: "방송이 끝났어요.",
  OPERATOR: "운영자가 방송을 끝냈어요.",
  TIME_LIMIT: "최대 방송 시간이 지나 방송이 저절로 끝났어요.",
};

type Props = {
  id: number;
  title: string;
  initialStatus: BroadcastStatus;
  monitoring: boolean;
};

/** 송출과 방송 조작은 진행자만, 진행 상황과 실적은 맡긴 기업도 본다. */
export function HostControls({ id, title, initialStatus, monitoring }: Props) {
  const member = useMember();
  const [status, setStatus] = useState<LocalStatus>(initialStatus);
  const queries = useQueryClient();
  const live = useLive(id);
  const viewerCount = useViewerCount(live);
  const query = broadcastQuery(id);
  const { data: seen } = useQuery(query);
  // 시간이 지나면 서버가 끝낸다. 연결이 끊긴 사이에 끝난 것도 다시 이어질 때 안다.
  useReadAgain(live, query.queryKey);
  const [ended, setEnded] = useState<{ endReason: EndReason }>();
  const [started, setStarted] = useState<{ playbackUrl: string | null }>();
  const sync = useRef({
    seen: seen?.status,
    started: false,
    ended: false,
  });
  useEffect(() => {
    sync.current = {
      seen: seen?.status,
      started: !!started,
      ended: !!ended,
    };
  }, [seen?.status, started, ended]);

  useNews(live, "BROADCAST_ENDED", (news: { endReason: EndReason }) => {
    sync.current.ended = true;
    setEnded(news);
  });
  const notice = useNotice(seen, live);
  const { current, introduced } = useCurrentProduct(seen, live);

  const change = useCallback(
    (next: LocalStatus) => {
      // 시작 응답을 기다리던 중 이미 종료했다면 늦은 응답을 버린다.
      setStatus((before) => (before === "ENDED" ? before : next));
      if (next !== "LIVE" && next !== "ENDED") return;
      // 켠 뒤에야 저절로 끝날 때가 정해진다.
      void queries.invalidateQueries(broadcastQuery(id));
    },
    [queries, id],
  );

  const failStart = useCallback(
    (code: string) => {
      const next = localAfterStartFailure(
        code,
        sync.current.seen,
        sync.current.started,
        sync.current.ended,
      );
      change(next);
      return next;
    },
    [change],
  );

  // OnAir가 실패 직후 다시 읽기 전에 구독한다. 그 조회도 실패하면 재연결 때의 조회를 기다린다.
  useLayoutEffect(() => {
    if (status !== "START_UNKNOWN") return;
    return watchStartResult(queries, broadcastQuery(id).queryKey, (actual) => {
      setStatus((before) => resolveUnknownStart(before, actual));
    });
  }, [status, queries, id]);

  useNews(live, "BROADCAST_STARTED", (news: { playbackUrl: string | null }) => {
    sync.current.started = true;
    setStarted(news);
    if (!monitoring && !ended) {
      setStatus((before) => resolveUnknownStart(before, "LIVE"));
      // 시작 소식에는 자동 종료 시각이 없어 대기하던 진행자 탭이나 응답을 잃은 탭도 한 번 읽는다.
      if (status === "SCHEDULED" || status === "START_UNKNOWN")
        void queries.invalidateQueries(broadcastQuery(id));
    }
  });
  const products = useIntroduce(id, current, introduced);
  const { now, otherTab } = studioState(
    status,
    seen?.status,
    !!started,
    !!ended,
  );
  const screen = useFullscreen(now !== "ENDED");
  const lastProduct = seen?.products.find((p) => p.id === current?.productId);
  const presenting = now !== "ENDED" && !monitoring && !otherTab;
  const dashboard = (
    <>
      <LiveMetricsRow
        id={id}
        status={now}
        monitoring={monitoring}
        viewerCount={viewerCount}
      />
      {monitoring ? (
        <div className="wide:hidden">
          <NoticeBar notice={now === "LIVE" ? notice : null} />
        </div>
      ) : (
        <NoticeForm id={id} status={now} notice={notice} />
      )}
      {member?.role === "COMPANY" && (
        <div className="flex flex-wrap gap-2 px-4 py-2">
          <LinkButton
            to={`/seller/inquiries?broadcastId=${id}`}
            target="_blank"
            rel="noopener"
          >
            라이브 Q&A<span className="sr-only"> (새 창)</span>
          </LinkButton>
          <LinkButton
            tone="plain"
            to="/seller/inquiries"
            target="_blank"
            rel="noopener"
          >
            상품 문의함 열기<span className="sr-only"> (새 창)</span>
          </LinkButton>
        </div>
      )}
    </>
  );
  return (
    <div
      ref={screen.root}
      data-presenting={presenting || undefined}
      data-expanded={screen.full || undefined}
      className={STAGE_GRID}
      data-status={now}
      data-monitoring={monitoring || undefined}
    >
      {now === "ENDED" ? (
        <Ended
          monitoring={monitoring}
          id={id}
          title={title}
          reason={ended?.endReason ?? seen?.endReason ?? null}
          product={lastProduct}
          recorded={!!seen?.recorded}
        />
      ) : monitoring ? (
        <CompanyStage
          screen={screen}
          id={id}
          title={title}
          live={now === "LIVE"}
          playbackUrl={seen?.playbackUrl ?? (started ?? seen)?.playbackUrl}
          product={current?.endedMs === null ? lastProduct : undefined}
          disconnected={live.connection === "lost"}
        />
      ) : (
        <OnAir
          screen={screen}
          id={id}
          title={title}
          live={now === "LIVE"}
          otherTab={otherTab}
          startedAt={seen?.startedAt ?? null}
          endsAt={seen?.endsAt ?? null}
          speechToText={seen?.speechToText}
          onChange={change}
          connection={live}
          viewerCount={viewerCount}
          onStartFailure={failStart}
          dashboard={dashboard}
          products={products}
          disconnected={live.connection === "lost"}
        />
      )}
      {seen ? (
        <ChatArea
          broadcast={{ ...seen, status: now }}
          notice={notice}
          live={live}
          overCamera
        />
      ) : (
        <p
          role="status"
          className="host-chat-wait col-start-1 row-start-3 flex min-h-[69px] items-center p-4 text-body-14 text-gray-500 wide:col-start-2 wide:row-span-full wide:items-start wide:border-l wide:border-gray-200"
        >
          {products.unread
            ? "방송을 다시 불러오면 채팅도 볼 수 있어요."
            : "채팅을 불러오는 중"}
        </p>
      )}
      {!presenting && (
        <div className="control-panel col-start-1 min-h-0 min-w-0 overflow-y-auto pb-[env(safe-area-inset-bottom)] narrow:row-start-5 wide:row-start-4">
          {dashboard}
          <HostProducts
            products={products}
            live={now === "LIVE"}
            monitoring={monitoring}
          />
        </div>
      )}
    </div>
  );
}

type OnAirProps = {
  dashboard: ReactNode;
  startedAt: string | null;
  screen: StageScreen;
  id: number;
  title: string;
  live: boolean;
  otherTab: boolean;
  endsAt: string | null;
  /** 말을 듣는 서버인가. 방송을 아직 읽지 못했으면 undefined. */
  speechToText: boolean | undefined;
  connection: Live;
  viewerCount: number | undefined;
  onChange: (status: LocalStatus) => void;
  onStartFailure: (code: string) => LocalStatus;
  products: Introduce;
  disconnected: boolean;
};

/** 끝난 뒤. 틀은 방송 중과 같고 영상 자리에서 알린다. */
function Ended({
  monitoring,
  id,
  title,
  reason,
  product,
  recorded,
}: {
  recorded: boolean;
  monitoring: boolean;
  id: number;
  title: string;
  reason: EndReason | null;
  product?: BroadcastProduct;
}) {
  return (
    <Stage
      monitoring={monitoring}
      title={title}
      status="끝난 방송"
      power={
        <LinkButton to="/studio" className="shrink-0 px-3! lg:min-w-30">
          내 방송으로
        </LinkButton>
      }
      controls={
        product ? (
          <CurrentItem product={product} label="마지막에 소개한 상품" />
        ) : (
          <p className="text-body-14 text-gray-500">
            끝난 방송은 다시 켤 수 없어요.
          </p>
        )
      }
    >
      <div className="flex size-full flex-col items-center justify-center-safe gap-3 overflow-y-auto p-3 text-center">
        {/* 운영자가 적은 이유까지 놓으면 휴대폰에서는 그림이 설 자리가 없다. */}
        <img
          src={presenter}
          alt=""
          className={`min-h-0 w-28 object-contain lg:w-40 ${reason === "OPERATOR" ? "narrow:hidden" : ""}`}
        />
        <p
          role="alert"
          className="shrink-0 text-title-16 font-extrabold break-keep lg:text-heading-20"
        >
          {END_MESSAGE[reason ?? "HOST"]}
        </p>
        {reason === "OPERATOR" && <OperatorNote id={id} />}
        <div className="flex flex-wrap justify-center gap-2">
          <LinkButton to={`/broadcasts/${id}/report`} tone="primary">
            리포트 보기
          </LinkButton>
          {recorded && (reason === "HOST" || reason === "TIME_LIMIT") && (
            <LinkButton to={`/broadcasts/${id}`} tone="plain">
              다시보기 확인
            </LinkButton>
          )}
        </div>
      </div>
    </Stage>
  );
}

/** 모두가 받는 소식에는 이유가 없다. 자기 방송만 나오는 목록에서 읽는다. */
function OperatorNote({ id }: { id: number }) {
  // 바깥의 StudioBroadcastPage는 다시 읽다 실패한 것을 알리지 않는다. 여기서 알리고 다시 읽게 한다.
  const { data, error, refetch } = useQuery(myBroadcastsQuery);
  const note = data?.find((each) => each.id === id)?.endNote;
  if (note) return <p className="max-w-full wrap-anywhere">이유: {note}</p>;
  if (!error) return null;
  return (
    <>
      <p>이유를 불러오지 못했어요. {error.message}</p>
      {error.code === "UNAUTHORIZED" ? (
        <LoginLink />
      ) : (
        <Button tone="plain" onClick={() => refetch()}>
          다시 불러오기
        </Button>
      )}
    </>
  );
}

/** 초마다 송출과 상품 목록까지 다시 그리지 않도록 이 줄만 갱신한다. */
function BroadcastTime({ startedAt }: { startedAt: string }) {
  const now = useNow();
  return (
    <span role="timer" aria-label="방송 경과 시간">
      {elapsed(Math.max(0, now - Date.parse(startedAt)))}
    </span>
  );
}

function MuteTime() {
  const [since] = useState(Date.now);
  const now = useNow();
  return (
    <>
      마이크 꺼짐{" "}
      <span
        role="timer"
        aria-label="음소거 시간"
        aria-live="off"
        className="tabular-nums"
      >
        {elapsed(Math.max(now - since, 0))}
      </span>{" "}
      · 음성 인식 정지
    </>
  );
}

function OnAir({
  screen,
  dashboard,
  startedAt,
  id,
  title,
  live,
  otherTab,
  endsAt,
  speechToText: initialSpeech,
  onChange,
  connection,
  viewerCount,
  onStartFailure,
  products,
  disconnected,
}: OnAirProps) {
  const [camera, retry] = useCamera(!otherTab);
  const stream = !otherTab && camera.state === "on" ? camera.stream : null;
  const devices = useDevices(stream);
  const [mirror, flip] = useState(false);
  const [micOff, setMicOff] = useState(false);
  // 음성 인식과 송출은 같은 입력 트랙을 쓴다. 재연결 때도 두 연결이 열리기 전에 직접 끈 상태를 복원한다.
  useLayoutEffect(() => {
    if (!stream) return;
    for (const track of stream.getAudioTracks()) track.enabled = !micOff;
  }, [stream, micOff]);
  // 켜기를 누르면 영상부터 잇고, 이어진 뒤에 방송을 켠다. 들어온 시청자가 빈 화면을 보지 않게 하려는 것이다.
  // 마이크를 바꾸거나 기기를 다시 연결하면 새 스트림에서 직접 켜기를 눌러야 한다.
  const [requested, setRequested] = useState<string>();
  const pressed = !!stream && requested === stream.id;
  const endsAtMs = endsAt === null ? null : Date.parse(endsAt);
  const endsSoon = usePast(endsAtMs && endsAtMs - WARN_MS);
  const serverLate = usePast(endsAtMs && endsAtMs + SERVER_LATE_MS);
  const detection = useQuery({
    ...speechListeningQuery(id),
    enabled: !otherTab,
    refetchInterval: 5000,
    refetchIntervalInBackground: true,
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });
  const settings = detection.isFetchedAfterMount ? detection.data : undefined;
  const speechToText = settings?.speechToText ?? initialSpeech;
  const [notListening, hears] = useSpeech(
    id,
    stream,
    // 다른 창에서 켰으면 그 창이 듣는다. 여기서 표를 받으면 그 창이 듣던 것이 끊긴다.
    live && !otherTab && !serverLate && !!settings?.speechToText,
    settings?.revision,
  );
  const [video, setVideo] = useState({ lost: false, rejoinedAt: 0 });
  const warnings = useSpeechWarnings(
    id,
    connection,
    hears,
    speechToText,
    video,
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<{
    phase: "start" | "end";
    message: string;
  }>();
  const [sending, unblockSound] = useSender({
    id,
    stream,
    wanted: (pressed || live) && !otherTab && !serverLate,
    live,
    changingCamera: camera.state === "on" && camera.changing === "camera",
    silent: live && (warnings.soundOff || micOff),
    onVideo: (joined) => {
      const now = clock();
      setVideo(({ lost, rejoinedAt }) => ({
        lost: !joined,
        // 처음 이어진 것은 다시 이은 것이 아니다.
        rejoinedAt: joined && lost ? now : rejoinedAt,
      }));
    },
    onStartError: (message) => {
      setError({ phase: "start", message });
      setRequested(undefined);
    },
  });
  const shownError =
    live && error?.phase === "start" ? undefined : error?.message;

  // 켜지 못했거나 보내다 멈췄으면, 소식이 끊긴 사이에 방송이 끝났을 수 있다. 다시 읽어 실제 상태를 맞춘다.
  const reread = products.refetch;
  const stopped = sending.state === "failed" || shownError !== undefined;
  useEffect(() => {
    if (stopped) void reread();
  }, [stopped, reread]);

  const ready = sending.state === "on" || sending.state === "none";
  useEffect(() => {
    if (!pressed || live || !ready) return;
    onChange("STARTING");
    startBroadcast(id).then(
      (answer) => onChange(answer.status),
      (failure: ApiError) => {
        const next = onStartFailure(failure.code);
        setRequested(undefined);
        // 이미 시작 소식이나 조회로 방송 중이거나 끝났음을 확인했다면 실패 문구를 띄우지 않는다.
        if (next === "LIVE" || next === "ENDED") return;
        setError({ phase: "start", message: failure.message });
      },
    );
  }, [pressed, live, ready, id, onChange, onStartFailure]);

  const end = () => {
    setBusy(true);
    setError(undefined);
    endBroadcast(id)
      .then(
        (answer) => onChange(answer.status),
        (failure: ApiError) =>
          setError({ phase: "end", message: failure.message }),
      )
      .finally(() => setBusy(false));
  };

  const usable = camera.state === "on" && camera.micOn;
  const starting = !live && pressed;
  const [preparing, prepare] = useState<MediaStream>();
  const counting =
    !!preparing &&
    preparing === stream &&
    usable &&
    !camera.changing &&
    !starting &&
    !live;
  if (preparing && !counting) prepare(undefined);
  const statusInAlert = live && !otherTab && camera.state === "off";
  const captureHelp =
    camera.state === "off" ? (
      <div
        role="alert"
        className="capture-help flex w-full items-center justify-between gap-3 text-body-14 break-keep"
      >
        <p>{camera.help}</p>
        <div
          className={`flex shrink-0 flex-col items-start gap-1 ${statusInAlert ? "narrow:order-first" : ""}`}
        >
          {statusInAlert && (
            <span className="wide:hidden">
              <StatusBadge status="LIVE" />
            </span>
          )}
          <Button tone="plain" className="px-3!" onClick={retry}>
            다시 확인하기
          </Button>
        </div>
      </div>
    ) : camera.state === "on" && !camera.micOn ? (
      <p role="alert" className="text-body-14 text-danger">
        마이크가 꺼져 있어요. 기기나 마이크의 음소거를 풀어 주세요.
      </p>
    ) : null;

  const stage = (
    <Stage
      title={title}
      disconnected={disconnected}
      statusInAlert={statusInAlert}
      tools={
        <StageTools
          screen={screen}
          live={live}
          id={id}
          mic={
            live && !otherTab && stream
              ? { active: micOff, toggle: () => setMicOff(!micOff) }
              : undefined
          }
          mirror={
            stream ? { active: mirror, toggle: () => flip(!mirror) } : undefined
          }
        />
      }
      status={
        !live ? (
          "시작 전 · 시청자에게 보이지 않아요"
        ) : (
          <>
            {startedAt && <BroadcastTime startedAt={startedAt} />}
            {endsAt && !serverLate && (
              <>
                {startedAt && " · "}
                <time
                  dateTime={endsAt}
                  title={koreanTime(endsAt)}
                  role={endsSoon ? "alert" : undefined}
                  className={endsSoon ? "font-bold text-danger" : ""}
                >
                  {toKoreanInput(new Date(endsAt)).slice(-5)}{" "}
                  {endsSoon ? "곧 끝나요" : "자동 종료"}
                </time>
              </>
            )}
            <span
              role="status"
              className={
                connection.connection === "open"
                  ? "max-lg:sr-only"
                  : "text-warning"
              }
            >
              {startedAt || (endsAt && !serverLate) ? " · " : ""}
              {connection.connection === "lost"
                ? "재연결 중"
                : connection.connection === "open"
                  ? "실시간 연결됨"
                  : "연결 중"}
            </span>
          </>
        )
      }
      power={
        live ? (
          <EndButton id={id} startedAt={startedAt} busy={busy} onEnd={end} />
        ) : (
          usable && (
            <Button
              className="min-w-24 shrink-0 gap-1 px-3! lg:min-w-30 lg:gap-2"
              disabled={starting || !!camera.changing}
              tone={counting ? "plain" : "primary"}
              onClick={() => {
                setError(undefined);
                prepare(counting ? undefined : camera.stream);
              }}
            >
              <StudioIcon className="hidden size-5 min-[360px]:block" />
              {counting ? "시작 취소" : starting ? "켜는 중" : "방송 켜기"}
            </Button>
          )
        )
      }
      alerts={
        <>
          {live && <SpeechWarningBox {...warnings} micOff={micOff} />}
          {live && endsAt && serverLate && (
            <p role="alert" className="text-danger">
              최대 방송 시간이 지나 영상을 멈췄어요. 서버와 다시 이어지면 방송이
              끝나요.
            </p>
          )}
          {notListening && (
            <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
              <p role="status">{notListening.why}</p>
              {notListening.resume && (
                <Button tone="plain" onClick={notListening.resume}>
                  여기서 확인하기
                </Button>
              )}
            </div>
          )}
          {live &&
            !micOff &&
            sending.state === "on" &&
            sending.soundBlocked && (
              <div role="alert" className="flex items-center gap-3">
                <p>소리가 나가지 않고 있어요.</p>
                <Button onClick={unblockSound}>소리 보내기</Button>
              </div>
            )}
          {live && !otherTab && captureHelp}
          {!otherTab && camera.state === "on" && camera.message && (
            <div className="flex items-center justify-between gap-2">
              <p role="alert" className="break-keep">
                {camera.message}
              </p>
              <Button
                tone="plain"
                className="size-11 shrink-0 px-0!"
                aria-label="기기 안내 닫기"
                onClick={() => camera.notify()}
              >
                <CloseIcon className="size-5" />
              </Button>
            </div>
          )}
          {live && !otherTab && sending.state === "failed" && (
            <p role="alert" className="text-danger">
              {sending.message}
            </p>
          )}
          {shownError && (
            <p role="alert" className="text-danger">
              {shownError}
            </p>
          )}
        </>
      }
      cameraControls={
        !otherTab &&
        camera.state === "on" && (
          <CameraControls
            camera={camera}
            devices={devices}
            disabled={counting || starting || busy || (live && !ready)}
            send={sending.state === "on" ? sending.sendVideo : undefined}
          />
        )
      }
      controls={
        live ? (
          <NextProduct products={products} startedAt={startedAt} />
        ) : usable ? (
          <MicCheck
            key={camera.stream.id}
            stream={camera.stream}
            otherMic={camera.otherMic}
            onPick={camera.pickMic}
            devices={devices}
            disabled={counting || starting || !!camera.changing}
          />
        ) : (
          (captureHelp ?? (
            <p role="status" className="text-body-14 text-gray-500">
              브라우저에서 카메라와 마이크 사용을 허용해 주세요.
            </p>
          ))
        )
      }
    >
      {live && !otherTab && <LeaveGuard id={id} />}
      {otherTab ? (
        <p
          role="status"
          className="flex h-full items-center justify-center p-4 text-center text-title-16 font-bold break-keep lg:text-heading-20"
        >
          다른 창에서 방송을 시작했어요.
        </p>
      ) : (
        <>
          <Preview camera={camera} live={live} mirror={mirror} />
          {counting && (
            <StartCountdown
              stream={preparing}
              onCancel={() => prepare(undefined)}
              onReady={() => {
                prepare(undefined);
                setRequested(preparing.id);
              }}
            />
          )}
        </>
      )}
      <div
        className={`absolute top-2 left-2 flex flex-wrap items-center gap-2 text-caption-12 lg:top-4 lg:left-4 ${statusInAlert ? "narrow:hidden" : ""}`}
      >
        {live ? (
          <>
            <StatusBadge status="LIVE" />
            <ViewerCountBadge count={viewerCount} />
            {!otherTab && (
              <span
                role="status"
                className="rounded-md bg-white/95 px-2 font-bold text-gray-900"
              >
                {micOff ? (
                  <MuteTime />
                ) : detection.error ? (
                  "욕설 감지 설정 확인 실패"
                ) : !settings ? (
                  "욕설 감지 확인 중"
                ) : !speechToText ? (
                  "욕설 감지 꺼짐"
                ) : hears ? (
                  "욕설 감지 중"
                ) : (
                  "욕설 감지 대기"
                )}
              </span>
            )}
            {!otherTab && camera.state !== "off" && !serverLate && (
              <span
                role="status"
                className={`rounded-md bg-white/95 px-2 font-bold leading-6 ${sending.state === "failed" || sending.state === "none" ? "text-danger" : sending.state === "on" ? "text-success" : "text-gray-900"}`}
              >
                {camera.state === "asking"
                  ? "카메라와 마이크를 켜는 중"
                  : SENDING[sending.state]}
              </span>
            )}
          </>
        ) : (
          <>
            <RecordingNotice id={id} />
            {speechToText && (
              <p className="mr-2 rounded-sm bg-white/95 px-2 py-1 break-keep">
                위험한 말이 나오면 소리가 잠시 꺼져요. 바로잡으면 다시 나가요.
                위험 발언은 걸린 말과 시각, 풀린 시각과 방법을 기록해요. AI
                타임라인을 켜면 개인정보를 가린 자막도 최대 7일 보관해요.
              </p>
            )}
          </>
        )}
      </div>
    </Stage>
  );
  return (
    <>
      {stage}
      {!otherTab && (
        <div className="host-panel control-panel">
          <TimelineControls
            id={id}
            live={live}
            products={products}
            connection={connection}
            hears={hears}
            muted={micOff || (camera.state === "on" && !camera.micOn)}
          />
          <div className="host-tools">{dashboard}</div>
        </div>
      )}
    </>
  );
}

function Preview({
  camera,
  live,
  mirror,
}: {
  camera: Camera;
  live: boolean;
  mirror: boolean;
}) {
  const video = useRef<HTMLVideoElement>(null);
  const track = camera.state === "on" ? camera.video : null;

  useEffect(() => {
    const element = video.current;
    if (!element) return;
    element.srcObject = track ? new MediaStream([track]) : null;
    return () => {
      element.srcObject = null;
    };
  }, [track]);

  return (
    <>
      {/* 자기 목소리가 스피커로 되돌아오지 않게 소리를 끈다. */}
      <video
        ref={video}
        aria-label="내 카메라"
        style={mirror ? { transform: "scaleX(-1)" } : undefined}
        data-state={track ? "playing" : undefined}
        autoPlay
        muted
        playsInline
        className="size-full object-contain"
      />
      {track && (
        <CameraTransition
          video={video}
          mirror={mirror}
          changing={camera.state === "on" && camera.changing === "camera"}
        />
      )}
      {/* 방송 중에는 위쪽에서 기기 상태와 해결 방법을 안내한다. 중앙에 두면 휴대폰 채팅과 겹친다. */}
      {camera.state !== "on" && (
        <p
          className={`preview-state absolute inset-0 flex flex-col items-center justify-center gap-3 p-4 text-center text-title-16 font-bold lg:text-heading-20 ${live ? "narrow:hidden" : ""}`}
        >
          <StudioIcon className="size-9 lg:size-12" />
          {camera.state === "asking"
            ? "카메라와 마이크를 켜는 중"
            : "카메라가 꺼져 있어요"}
        </p>
      )}
    </>
  );
}
