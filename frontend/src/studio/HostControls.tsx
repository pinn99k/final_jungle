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
import { ChatArea } from "../broadcast/ChatArea";
import { Tabs } from "../broadcast/Tabs";
import { useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { koreanTime } from "../ui/format";
import { Button, LinkButton, Todo } from "../ui/parts";
import { HostProducts } from "./HostProducts";
import { LeaveGuard } from "./LeaveGuard";
import { RecordingNotice } from "./RecordingNotice";
import { type Camera, useCamera } from "./useCamera";
import { usePast } from "./usePast";
import { type Sending, useSender } from "./useSender";
import { useSpeech } from "./useSpeech";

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

type Props = { id: number; title: string; initialStatus: BroadcastStatus };

/** 진행하는 사람이 방송을 켜고, 상품을 넘기고, 채팅을 보고, 끝내는 자리. */
export function HostControls({ id, title, initialStatus }: Props) {
  const [status, setStatus] = useState(initialStatus);
  const queries = useQueryClient();
  const live = useLive(id);
  const [tab, setTab] = useState<"products" | "chat">("products");
  const query = broadcastQuery(id);
  const { data: seen } = useQuery(query);
  // 시간이 지나면 서버가 끝낸다. 연결이 끊긴 사이에 끝난 것도 다시 이어질 때 안다.
  useReadAgain(live, query.queryKey);
  const [ended, setEnded] = useState<{ endReason: EndReason }>();
  useNews(live, "BROADCAST_ENDED", setEnded);

  const change = useCallback(
    (next: BroadcastStatus) => {
      setStatus(next);
      // 켠 뒤에야 저절로 끝날 때가 정해진다.
      void queries.invalidateQueries(broadcastQuery(id));
    },
    [queries, id],
  );

  // 끝난 방송은 다시 켜지지 않으므로 하나라도 끝났다고 하면 끝난 것이다.
  if (status === "ENDED" || ended || seen?.status === "ENDED") {
    const reason = ended?.endReason ?? seen?.endReason;
    return (
      <section aria-label="방송 켜기" className="p-4">
        <h1 className="mb-3 text-heading-24 font-bold wrap-anywhere">
          {title}
        </h1>
        <p className="mb-3">
          {reason === "TIME_LIMIT"
            ? "최대 방송 시간이 지나 방송이 저절로 끝났어요."
            : reason === "OPERATOR"
              ? "운영자가 방송을 끝냈어요."
              : reason === "PROFANITY"
                ? "심한 욕설이 나와 방송이 끝났어요."
                : "방송이 끝났어요."}{" "}
          끝난 방송은 다시 켤 수 없어요.
        </p>
        {reason === "OPERATOR" && <OperatorNote id={id} />}
        <div className="flex flex-wrap gap-2">
          <LinkButton to={`/broadcasts/${id}/report`}>리포트 보기</LinkButton>
          <LinkButton to="/studio">내 방송으로</LinkButton>
        </div>
      </section>
    );
  }
  return (
    <div className="flex h-full flex-col lg:grid lg:grid-cols-[minmax(0,1fr)_360px] lg:grid-rows-[auto_minmax(0,1fr)]">
      <div className="shrink-0">
        <OnAir
          id={id}
          title={title}
          status={status}
          endsAt={seen?.endsAt ?? null}
          speechToText={seen?.speechToText}
          onChange={change}
        />
        {status === "SCHEDULED" && (
          <div className="px-4">
            <RecordingNotice id={id} />
            {seen?.speechToText && (
              <p className="mb-3 text-body-14 text-dark-muted">
                심한 욕설이 나오면 방송이 저절로 끝나요. 그래서 말소리를 글자로
                바꿔 확인해요. 소리와 글자는 저장하지 않고, 방송을 끝나게 한
                말과 그 시각만 남겨요.
              </p>
            )}
          </div>
        )}
      </div>
      <div className="min-h-80 flex-1 pb-[env(safe-area-inset-bottom)] lg:contents">
        {/* 넓은 화면에서는 채팅을 보면서 상품을 넘기게 둘 다 펼친다. */}
        <Tabs
          openWhenWide
          selected={tab}
          onSelect={setTab}
          tabs={[
            {
              name: "products",
              label: "상품",
              wideClassName: "lg:col-start-1 lg:row-start-2",
              children: (
                <>
                  <HostProducts id={id} live={status === "LIVE"} />
                  <Todo flow="플로우 7. 손동작으로 방송 진행하기">
                    손동작으로 상품 넘기기와 채팅 접기
                  </Todo>
                </>
              ),
            },
            {
              name: "chat",
              label: "채팅",
              wideClassName:
                "lg:col-start-2 lg:row-span-2 lg:row-start-1 lg:border-l lg:border-dark-line",
              children: seen && (
                <ChatArea broadcast={{ ...seen, status }} live={live} />
              ),
            },
          ]}
        />
      </div>
    </div>
  );
}

/** 모두가 받는 소식에는 이유가 없다. 자기 방송만 나오는 목록에서 읽는다. */
function OperatorNote({ id }: { id: number }) {
  // 읽지 못하면 바깥의 StudioBroadcastPage가 알리고 다시 읽게 한다.
  const { data } = useQuery(myBroadcastsQuery);
  const note = data?.find((each) => each.id === id)?.endNote;
  return note && <p className="mb-3 wrap-anywhere">이유: {note}</p>;
}

type OnAirProps = {
  id: number;
  title: string;
  status: BroadcastStatus;
  endsAt: string | null;
  /** 말을 듣는 서버인가. 방송을 아직 읽지 못했으면 undefined. */
  speechToText: boolean | undefined;
  onChange: (status: BroadcastStatus) => void;
};

function OnAir({
  id,
  title,
  status,
  endsAt,
  speechToText,
  onChange,
}: OnAirProps) {
  const [camera, retry] = useCamera();
  // 켜기를 누르면 영상부터 잇고, 이어진 뒤에 방송을 켠다. 들어온 시청자가 빈 화면을 보지 않게 하려는 것이다.
  const [pressed, setPressed] = useState(false);
  const live = status === "LIVE";
  const endsAtMs = endsAt === null ? null : Date.parse(endsAt);
  const endsSoon = usePast(endsAtMs && endsAtMs - WARN_MS);
  const serverLate = usePast(endsAtMs && endsAtMs + SERVER_LATE_MS);
  const [sending, unblockSound] = useSender(
    id,
    camera.state === "on" ? camera.stream : null,
    (pressed || live) && !serverLate,
    live,
  );
  const notListening = useSpeech(
    id,
    camera.state === "on" ? camera.stream : null,
    live && !serverLate,
    speechToText,
  );
  const [busy, setBusy] = useState(false);
  const [asking, setAsking] = useState(false);
  const [error, setError] = useState<string>();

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
      .finally(() => {
        setBusy(false);
        setAsking(false);
      });
  };
  const failed = !live && sending.state === "failed";

  return (
    <section aria-label="방송 켜기">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 px-4 py-2">
        <div className="min-w-0 flex-1">
          <h1 className="truncate text-title-16 font-bold">{title}</h1>
          <p className="text-caption-13 text-dark-muted">
            {!live
              ? "시작 전 · 아직 시청자에게 보이지 않아요"
              : endsAt && !serverLate && !endsSoon
                ? `${koreanTime(endsAt)}에 저절로 끝나요`
                : "방송 중"}
          </p>
        </div>
        {live && !asking && (
          <Button tone="danger" onClick={() => setAsking(true)}>
            방송 끝내기
          </Button>
        )}
        {asking && live && (
          <div className="flex w-full flex-wrap items-center gap-2">
            <p className="w-full text-body-14">
              정말 끝낼까요? 끝난 방송은 다시 켤 수 없어요.
            </p>
            <Button
              tone="plain"
              disabled={busy}
              onClick={() => setAsking(false)}
            >
              계속 방송하기
            </Button>
            <Button tone="danger" disabled={busy} onClick={end}>
              끝내기
            </Button>
          </div>
        )}
      </div>
      <Preview camera={camera} live={live} />
      <div className="flex flex-col items-start gap-2 px-4 py-2 empty:hidden">
        {live && (
          <>
            <LeaveGuard />
            {camera.state === "on" && !serverLate && (
              <p role="status" className="text-body-14">
                {SENDING[sending.state]}
              </p>
            )}
            {notListening && (
              // 낮은 노트북에서 아래의 '다음 상품' 버튼이 잘리지 않게 자리가 있으면 한 줄에 둔다.
              <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
                <p role="status" className="text-body-14">
                  {notListening.why}
                </p>
                {notListening.resume && (
                  <Button tone="plain" onClick={notListening.resume}>
                    여기서 확인하기
                  </Button>
                )}
              </div>
            )}
            {endsAt && serverLate && (
              <p role="alert" className="text-dark-danger">
                최대 방송 시간이 지나 영상을 멈췄어요. 서버와 다시 이어지면
                방송이 끝나요.
              </p>
            )}
            {endsAt && endsSoon && !serverLate && (
              <p role="alert" className="text-dark-danger">
                곧 방송이 끝나요. {koreanTime(endsAt)}에 저절로 끝나니 마무리해
                주세요.
              </p>
            )}
            {sending.state === "failed" && (
              <p role="alert" className="text-dark-danger">
                {sending.message}
              </p>
            )}
            {sending.state === "on" && sending.soundBlocked && (
              <div role="alert" className="flex items-center gap-3">
                <p>소리가 나가지 않고 있어요.</p>
                <Button onClick={unblockSound}>소리 보내기</Button>
              </div>
            )}
          </>
        )}
        {!live && camera.state === "on" && camera.micOn && (
          <Button
            className="min-h-14 w-full"
            disabled={pressed && !failed}
            onClick={() => {
              setError(undefined);
              setPressed(true);
              if (failed) sending.retry();
            }}
          >
            {pressed && !failed ? "켜는 중" : "방송 켜기"}
          </Button>
        )}
        {camera.state === "off" && (
          <div role="alert">
            <p className="mb-3">{camera.help}</p>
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
        {failed && (
          <p role="alert" className="text-dark-danger">
            {sending.message}
          </p>
        )}
        {error && (
          <p role="alert" className="text-dark-danger">
            {error}
          </p>
        )}
      </div>
    </section>
  );
}

function Preview({ camera, live }: { camera: Camera; live: boolean }) {
  const video = useRef<HTMLVideoElement>(null);
  const stream = camera.state === "on" ? camera.stream : null;

  useEffect(() => {
    if (video.current) video.current.srcObject = stream;
  }, [stream]);

  return (
    <div className="relative aspect-video max-h-[50dvh] w-full overflow-hidden bg-black">
      {/* 자기 목소리가 스피커로 되돌아오지 않게 소리를 끈다. */}
      <video
        ref={video}
        aria-label="내 카메라"
        autoPlay
        muted
        playsInline
        className="size-full object-contain"
      />
      {live && (
        <b className="absolute top-2 left-2 rounded-xs bg-signal px-2 py-1 text-caption-12 text-white">
          방송 중
        </b>
      )}
      {camera.state !== "on" && (
        <p className="absolute inset-0 flex items-center justify-center p-4 text-center">
          {camera.state === "asking"
            ? "카메라와 마이크를 켜는 중"
            : "카메라가 꺼져 있어요"}
        </p>
      )}
    </div>
  );
}
