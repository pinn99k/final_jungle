import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiError } from "../api/client";
import {
  type BroadcastStatus,
  type EndReason,
  endBroadcast,
  startBroadcast,
} from "../api/broadcasts";
import { broadcastQuery, myBroadcastsQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { ChatArea } from "../broadcast/ChatArea";
import { NoticeBar } from "../broadcast/NoticeBar";
import { useCurrentProduct } from "../broadcast/useCurrentProduct";
import { useNotice } from "../broadcast/useNotice";
import { type Live, useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { koreanTime } from "../ui/format";
import { Button, LinkButton } from "../ui/parts";
import { CompanyStage } from "./CompanyStage";
import { HostProducts } from "./HostProducts";
import { EndButton } from "./EndButton";
import { GestureControls } from "./GestureControls";
import { LeaveGuard } from "./LeaveGuard";
import { LiveMetricsRow } from "./LiveMetricsRow";
import { MicCheck } from "./MicCheck";
import { NextProduct } from "./NextProduct";
import { NoticeForm } from "./NoticeForm";
import { RecordingNotice } from "./RecordingNotice";
import { SpeechWarningBox } from "./SpeechWarningBox";
import { Stage, STAGE_GRID } from "./Stage";
import { type Camera, useCamera } from "./useCamera";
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
  connecting: "영상을 잇는 중",
  on: "영상이 나가고 있어요",
  failed: "영상이 나가지 않아요",
  none: "이 서버는 영상을 보내지 않아요",
};

type Props = {
  id: number;
  title: string;
  initialStatus: BroadcastStatus;
  monitoring: boolean;
};

/** 송출과 방송 조작은 진행자만, 진행 상황과 실적은 맡긴 기업도 본다. */
export function HostControls({ id, title, initialStatus, monitoring }: Props) {
  const [status, setStatus] = useState(initialStatus);
  const queries = useQueryClient();
  const live = useLive(id);
  const query = broadcastQuery(id);
  const { data: seen } = useQuery(query);
  // 시간이 지나면 서버가 끝낸다. 연결이 끊긴 사이에 끝난 것도 다시 이어질 때 안다.
  useReadAgain(live, query.queryKey);
  const [ended, setEnded] = useState<{ endReason: EndReason }>();
  useNews(live, "BROADCAST_ENDED", setEnded);
  const notice = useNotice(seen, live);
  const { current } = useCurrentProduct(seen, live);

  const change = useCallback(
    (next: BroadcastStatus) => {
      setStatus(next);
      // 켠 뒤에야 저절로 끝날 때가 정해진다.
      void queries.invalidateQueries(broadcastQuery(id));
    },
    [queries, id],
  );

  // 기업이 시작 전 화면을 열어 두면 방송 상세보다 시작 소식이 먼저 올 수 있다.
  const [started, setStarted] = useState<{ playbackUrl: string | null }>();
  useNews(live, "BROADCAST_STARTED", setStarted);
  const products = useIntroduce(id);

  // 끝난 방송은 다시 켜지지 않으므로 하나라도 끝났다고 하면 끝난 것이다.
  const over = status === "ENDED" || !!ended || seen?.status === "ENDED";
  const now = over
    ? "ENDED"
    : monitoring && (started || seen?.status === "LIVE")
      ? "LIVE"
      : status;
  return (
    <div className={STAGE_GRID}>
      {over ? (
        <Ended
          monitoring={monitoring}
          id={id}
          title={title}
          reason={ended?.endReason ?? seen?.endReason ?? null}
        />
      ) : monitoring ? (
        <CompanyStage
          title={title}
          live={now === "LIVE"}
          playbackUrl={seen?.playbackUrl ?? (started ?? seen)?.playbackUrl}
          product={
            current?.endedMs === null
              ? seen?.products.find((p) => p.id === current.productId)?.name
              : undefined
          }
        />
      ) : (
        <OnAir
          id={id}
          title={title}
          status={status}
          endsAt={seen?.endsAt ?? null}
          speechToText={seen?.speechToText}
          onChange={change}
          connection={live}
          products={products}
        />
      )}
      {seen && (
        <ChatArea
          broadcast={{ ...seen, status: now }}
          notice={notice}
          live={live}
          overCamera
        />
      )}
      <div className="narrow:row-start-5 min-h-0 overflow-y-auto pb-[env(safe-area-inset-bottom)] wide:col-start-1 wide:row-start-4">
        <LiveMetricsRow id={id} status={now} />
        {monitoring ? (
          <div className="wide:hidden">
            <NoticeBar notice={now === "LIVE" ? notice : null} />
          </div>
        ) : (
          <>
            <NoticeForm id={id} status={now} notice={notice} />
            <GestureControls className="px-4 pt-2 wide:hidden" />
          </>
        )}
        <HostProducts
          products={monitoring ? { ...products, current } : products}
          live={now === "LIVE"}
          monitoring={monitoring}
        />
      </div>
    </div>
  );
}

type OnAirProps = {
  id: number;
  title: string;
  status: BroadcastStatus;
  endsAt: string | null;
  /** 말을 듣는 서버인가. 방송을 아직 읽지 못했으면 undefined. */
  speechToText: boolean | undefined;
  onChange: (status: BroadcastStatus) => void;
  connection: Live;
  products: Introduce;
};

/** 끝난 뒤. 틀은 방송 중과 같고 영상 자리에서 알린다. */
function Ended({
  monitoring,
  id,
  title,
  reason,
}: {
  monitoring: boolean;
  id: number;
  title: string;
  reason: EndReason | null;
}) {
  return (
    <Stage
      monitoring={monitoring}
      title={title}
      status="끝난 방송"
      power={<LinkButton to="/studio">내 방송으로</LinkButton>}
      controls={
        <p className="text-body-14 text-gray-500">
          끝난 방송은 다시 켤 수 없어요.
        </p>
      }
    >
      <div
        role="status"
        className="flex size-full flex-col items-center justify-center-safe gap-3 overflow-y-auto p-4 text-center"
      >
        <p>
          {reason === "TIME_LIMIT"
            ? "최대 방송 시간이 지나 방송이 저절로 끝났어요."
            : reason === "OPERATOR"
              ? "운영자가 방송을 끝냈어요."
              : "방송이 끝났어요."}
        </p>
        {reason === "OPERATOR" && <OperatorNote id={id} />}
        <LinkButton to={`/broadcasts/${id}/report`} tone="primary">
          리포트 보기
        </LinkButton>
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

function OnAir({
  id,
  title,
  status,
  endsAt,
  speechToText,
  onChange,
  connection,
  products,
}: OnAirProps) {
  const [camera, retry, pickMic] = useCamera();
  // 켜기를 누르면 영상부터 잇고, 이어진 뒤에 방송을 켠다. 들어온 시청자가 빈 화면을 보지 않게 하려는 것이다.
  const [pressed, setPressed] = useState(false);
  const live = status === "LIVE";
  const endsAtMs = endsAt === null ? null : Date.parse(endsAt);
  const endsSoon = usePast(endsAtMs && endsAtMs - WARN_MS);
  const serverLate = usePast(endsAtMs && endsAtMs + SERVER_LATE_MS);
  const notListening = useSpeech(
    id,
    camera.state === "on" ? camera.stream : null,
    live && !serverLate,
    speechToText,
  );
  // 다른 창이 듣고 있으면 그 창이 바로잡는 말을 듣는다.
  const warnings = useSpeechWarnings(
    id,
    connection,
    notListening !== undefined && !notListening.resume,
  );
  const [sending, unblockSound] = useSender(
    id,
    camera.state === "on" ? camera.stream : null,
    (pressed || live) && !serverLate,
    live,
    live && warnings.soundOff,
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  // 켜지 못했거나 보내다 멈췄으면, 소식이 끊긴 사이에 방송이 끝났을 수 있다. 다시 읽어 끝난 화면으로 바꾼다.
  const reread = products.refetch;
  const stopped = sending.state === "failed" || error !== undefined;
  useEffect(() => {
    if (stopped) void reread();
  }, [stopped, reread]);

  const ready = sending.state === "on" || sending.state === "none";
  useEffect(() => {
    if (!pressed || live || !ready) return;
    startBroadcast(id).then(
      (answer) => onChange(answer.status),
      (failure: ApiError) => {
        setError(failure.message);
        setPressed(false);
      },
    );
  }, [pressed, live, ready, id, onChange]);

  const end = () => {
    setBusy(true);
    setError(undefined);
    endBroadcast(id)
      .then(
        (answer) => onChange(answer.status),
        (failure: ApiError) => setError(failure.message),
      )
      .finally(() => setBusy(false));
  };
  const failed = !live && sending.state === "failed";

  const usable = camera.state === "on" && camera.micOn;

  return (
    <Stage
      title={title}
      status={
        !live ? (
          "시작 전 · 아직 시청자에게 보이지 않아요"
        ) : endsAt && !serverLate && !endsSoon ? (
          `${koreanTime(endsAt)}에 저절로 끝나요`
        ) : endsAt && !serverLate ? (
          // 끝날 때까지 떠 있으므로 버튼을 가리지 않게 이 줄에 적는다.
          <span role="alert" className="font-bold text-danger">
            곧 끝나요 · {koreanTime(endsAt)}
          </span>
        ) : (
          "방송 중"
        )
      }
      power={
        live ? (
          <EndButton busy={busy} onEnd={end} />
        ) : (
          usable && (
            <Button
              className="shrink-0"
              disabled={pressed && !failed}
              onClick={() => {
                setError(undefined);
                setPressed(true);
                if (failed) sending.retry();
              }}
            >
              {pressed && !failed ? "켜는 중" : "방송 켜기"}
            </Button>
          )
        )
      }
      alerts={
        <>
          {live && <SpeechWarningBox {...warnings} />}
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
          {live && sending.state === "on" && sending.soundBlocked && (
            <div role="alert" className="flex items-center gap-3">
              <p>소리가 나가지 않고 있어요.</p>
              <Button onClick={unblockSound}>소리 보내기</Button>
            </div>
          )}
          {camera.state === "off" && (
            <div role="alert" className="flex flex-wrap items-center gap-3">
              <p>{camera.help}</p>
              <Button tone="plain" onClick={retry}>
                다시 확인하기
              </Button>
            </div>
          )}
          {camera.state === "on" && !camera.micOn && (
            <p role="alert">
              마이크가 꺼져 있어요. 컴퓨터나 마이크의 음소거를 풀어 주세요.
            </p>
          )}
          {sending.state === "failed" && (
            <p role="alert" className="text-danger">
              {sending.message}
            </p>
          )}
          {error && (
            <p role="alert" className="text-danger">
              {error}
            </p>
          )}
        </>
      }
      controls={
        live ? (
          <NextProduct products={products} />
        ) : (
          usable && (
            <MicCheck
              stream={camera.stream}
              otherMic={camera.otherMic}
              onPick={pickMic}
            />
          )
        )
      }
    >
      {live && <LeaveGuard />}
      <Preview camera={camera} />
      <div className="absolute top-2 left-2 flex flex-wrap items-center gap-2 text-caption-12">
        {live ? (
          <>
            <b className="rounded-sm bg-signal px-2 py-1 text-white">방송 중</b>
            {camera.state === "on" && !serverLate && (
              <span
                role="status"
                className="rounded-sm bg-white/95 px-2 py-1 font-bold text-brand-600"
              >
                {SENDING[sending.state]}
              </span>
            )}
          </>
        ) : (
          <>
            <RecordingNotice id={id} />
            {speechToText && (
              <p className="rounded-sm bg-white/95 px-2 py-1 break-keep">
                위험한 말이 나오면 소리가 잠시 꺼져요. 바로잡으면 다시 나가요.
                그래서 말소리를 글자로 바꿔 확인해요. 소리와 글자는 저장하지
                않고, 걸린 말과 그 시각, 풀린 시각과 방법만 남겨요.
              </p>
            )}
          </>
        )}
      </div>
    </Stage>
  );
}

function Preview({ camera }: { camera: Camera }) {
  const video = useRef<HTMLVideoElement>(null);
  const stream = camera.state === "on" ? camera.stream : null;

  useEffect(() => {
    if (video.current) video.current.srcObject = stream;
  }, [stream]);

  return (
    <>
      {/* 자기 목소리가 스피커로 되돌아오지 않게 소리를 끈다. */}
      <video
        ref={video}
        aria-label="내 카메라"
        data-state={stream ? "playing" : undefined}
        autoPlay
        muted
        playsInline
        className="size-full object-contain"
      />
      {camera.state !== "on" && (
        // 좁은 화면에서는 꺼졌다는 안내가 이 자리를 덮는다.
        <p
          className={`absolute inset-0 flex items-center justify-center p-4 text-center ${camera.state === "off" ? "narrow:hidden" : ""}`}
        >
          {camera.state === "asking"
            ? "카메라와 마이크를 켜는 중"
            : "카메라가 꺼져 있어요"}
        </p>
      )}
    </>
  );
}
