import { useEffect, useRef, useState } from "react";
import type { ApiError } from "../api/client";
import {
  type BroadcastStatus,
  endBroadcast,
  startBroadcast,
} from "../api/broadcasts";
import { Button, LinkButton, Todo } from "../ui/parts";
import { type Camera, useCamera } from "./useCamera";

type Props = { id: number; initialStatus: BroadcastStatus };

/** 쇼호스트가 방송을 켜고 끝내는 자리. */
export function HostControls({ id, initialStatus }: Props) {
  const [status, setStatus] = useState(initialStatus);

  if (status === "ENDED") {
    return (
      <section aria-label="방송 켜기" className="mb-3">
        <p className="mb-3">방송이 끝났어요. 끝난 방송은 다시 켤 수 없어요.</p>
        <LinkButton to="/studio">내 방송으로</LinkButton>
      </section>
    );
  }
  return <OnAir id={id} status={status} onChange={setStatus} />;
}

type OnAirProps = {
  id: number;
  status: BroadcastStatus;
  onChange: (status: BroadcastStatus) => void;
};

function OnAir({ id, status, onChange }: OnAirProps) {
  const [camera, retry] = useCamera();
  const [busy, setBusy] = useState(false);
  const [asking, setAsking] = useState(false);
  const [error, setError] = useState<string>();

  const run = (request: Promise<{ status: BroadcastStatus }>) => {
    setBusy(true);
    setError(undefined);
    request
      .then(
        (answer) => onChange(answer.status),
        (failure: ApiError) => setError(failure.message),
      )
      .finally(() => {
        setBusy(false);
        setAsking(false);
      });
  };

  return (
    <section aria-label="방송 켜기" className="mb-3">
      <Preview camera={camera} />
      <Todo flow="플로우 1. 방송 켜고 보기">
        이 영상을 시청자에게 보내기. 아직은 이 화면에만 보인다
      </Todo>
      {status === "LIVE" ? (
        <>
          <p role="status" className="mb-3 font-bold text-red-700">
            방송 중
          </p>
          <div className="flex flex-wrap items-center gap-2">
            {asking ? (
              <>
                <p className="w-full">
                  정말 끝낼까요? 끝난 방송은 다시 켤 수 없어요.
                </p>
                <Button disabled={busy} onClick={() => run(endBroadcast(id))}>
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
          <Button disabled={busy} onClick={() => run(startBroadcast(id))}>
            방송 켜기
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
