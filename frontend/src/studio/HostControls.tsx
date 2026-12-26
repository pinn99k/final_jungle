import { useEffect, useRef, useState } from "react";
import type { ApiError } from "../api/client";
import {
  type BroadcastStatus,
  endBroadcast,
  startBroadcast,
} from "../api/broadcasts";
import { Button, LinkButton } from "../ui/parts";
import { HostProducts } from "./HostProducts";
import { RecordingNotice } from "./RecordingNotice";
import { type Camera, useCamera } from "./useCamera";
import { type Sending, useSender } from "./useSender";

const SENDING: Record<Sending["state"], string> = {
  off: "영상을 준비하는 중",
  connecting: "영상을 잇는 중",
  on: "영상이 나가고 있어요",
  failed: "영상이 나가지 않아요",
  none: "이 서버는 영상을 보내지 않아요",
};

type Props = { id: number; initialStatus: BroadcastStatus };

/** 진행하는 사람이 방송을 켜고 끝내는 자리. */
export function HostControls({ id, initialStatus }: Props) {
  const [status, setStatus] = useState(initialStatus);

  if (status === "ENDED") {
    return (
      <section aria-label="방송 켜기" className="mb-3">
        <p className="mb-3">방송이 끝났어요. 끝난 방송은 다시 켤 수 없어요.</p>
        <div className="flex flex-wrap gap-2">
          <LinkButton to={`/broadcasts/${id}/report`}>리포트 보기</LinkButton>
          <LinkButton to="/studio">내 방송으로</LinkButton>
        </div>
      </section>
    );
  }
  return (
    <>
      {status === "SCHEDULED" && <RecordingNotice id={id} />}
      <OnAir id={id} status={status} onChange={setStatus} />
      <HostProducts id={id} live={status === "LIVE"} />
    </>
  );
}

type OnAirProps = {
  id: number;
  status: BroadcastStatus;
  onChange: (status: BroadcastStatus) => void;
};

function OnAir({ id, status, onChange }: OnAirProps) {
  const [camera, retry] = useCamera();
  // 켜기를 누르면 영상부터 잇고, 이어진 뒤에 방송을 켠다. 들어온 시청자가 빈 화면을 보지 않게 하려는 것이다.
  const [pressed, setPressed] = useState(false);
  const live = status === "LIVE";
  const [sending, unblockSound] = useSender(
    id,
    camera.state === "on" ? camera.stream : null,
    pressed || live,
    live,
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
    <section aria-label="방송 켜기" className="mb-3">
      <Preview camera={camera} />
      {live ? (
        <>
          <p role="status" className="mb-3">
            <b className="text-red-700">방송 중</b>
            {camera.state === "on" && ` · ${SENDING[sending.state]}`}
          </p>
          {sending.state === "failed" && (
            <p role="alert" className="mb-3 text-red-700">
              {sending.message}
            </p>
          )}
          {sending.state === "on" && sending.soundBlocked && (
            <div role="alert" className="mb-3">
              <p className="mb-3">소리가 나가지 않고 있어요.</p>
              <Button onClick={unblockSound}>소리 보내기</Button>
            </div>
          )}
          <div className="flex flex-wrap items-center gap-2">
            {asking ? (
              <>
                <p className="w-full">
                  정말 끝낼까요? 끝난 방송은 다시 켤 수 없어요.
                </p>
                <Button disabled={busy} onClick={end}>
                  끝내기
                </Button>
                <Button
                  tone="plain"
                  disabled={busy}
                  onClick={() => setAsking(false)}
                >
                  계속 방송하기
                </Button>
              </>
            ) : (
              <>
                <Button onClick={() => setAsking(true)}>방송 끝내기</Button>
                <LinkButton to={`/broadcasts/${id}`}>
                  시청자 화면 보기
                </LinkButton>
              </>
            )}
          </div>
        </>
      ) : (
        camera.state === "on" &&
        camera.micOn && (
          <Button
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
        <p role="alert" className="mt-3 text-red-700">
          {sending.message}
        </p>
      )}
      {error && (
        <p role="alert" className="mt-3 text-red-700">
          {error}
        </p>
      )}
    </section>
  );
}

function Preview({ camera }: { camera: Camera }) {
  const video = useRef<HTMLVideoElement>(null);
  const stream = camera.state === "on" ? camera.stream : null;

  useEffect(() => {
    if (video.current) video.current.srcObject = stream;
  }, [stream]);

  return (
    <div className="relative mb-3 aspect-video max-w-2xl overflow-hidden rounded-lg bg-neutral-900">
      {/* 자기 목소리가 스피커로 되돌아오지 않게 소리를 끈다. */}
      <video
        ref={video}
        aria-label="내 카메라"
        autoPlay
        muted
        playsInline
        className="size-full object-cover"
      />
      {camera.state !== "on" && (
        <p className="absolute inset-0 flex items-center justify-center p-4 text-center text-white">
          {camera.state === "asking"
            ? "카메라와 마이크를 켜는 중"
            : "카메라가 꺼져 있어요"}
        </p>
      )}
    </div>
  );
}
