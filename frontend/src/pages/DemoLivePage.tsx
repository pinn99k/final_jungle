import { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { DemoLiveOffer } from "../broadcast/DemoPurchase";
import { type DemoChannel, demoChannels } from "../broadcast/demoChannels";
import { DemoChat } from "../broadcast/DemoChat";
import { OnAirBars } from "../broadcast/DemoLineup";
import { demoPalette } from "../broadcast/demoPalette";
import { useDemoPlayer } from "../broadcast/useDemoPlayer";
import { elapsed } from "../ui/format";
import { CloseIcon, PlayIcon } from "../ui/icons";
import { FOCUS, Missing, Notice } from "../ui/parts";
import "./demoLive.css";

export function DemoLivePage() {
  const { channelId } = useParams();
  const channel = demoChannels.find(({ id }) => id === channelId);
  const [solo, setSolo] = useState(false);
  useEffect(() => {
    if (!solo) return;
    function close(e: KeyboardEvent) {
      if (e.key === "Escape") setSolo(false);
    }
    document.addEventListener("keydown", close);
    return () => document.removeEventListener("keydown", close);
  }, [solo]);
  if (!channel) return <Missing>없는 모의 방송이에요.</Missing>;
  return (
    <section
      aria-label="모의 방송"
      data-palette={demoPalette(channel.product)}
      data-solo={solo}
      className="demo-room relative isolate grid h-full min-h-0"
    >
      <Stream
        key={channel.id}
        channel={channel}
        solo={solo}
        toggleSolo={() => setSolo(!solo)}
      />
      <nav
        aria-label="모의 방송 전환"
        className="demo-channels grid grid-cols-3 gap-1"
      >
        {demoChannels.map((other) => (
          <Link
            key={other.id}
            replace
            to={`/demo/live/${other.id}`}
            data-palette={demoPalette(other.product)}
            aria-current={other === channel ? "page" : undefined}
            aria-label={`${other.name} 모의 방송`}
            className={`demo-switch flex min-h-11 items-center justify-center gap-1.5 rounded-xl text-body-14 font-bold ${FOCUS}`}
          >
            <img
              src={other.product.image}
              alt=""
              className="size-8 rounded-lg object-cover"
            />
            {other.name}
          </Link>
        ))}
      </nav>
    </section>
  );
}

function Stream({
  channel,
  solo,
  toggleSolo,
}: {
  channel: DemoChannel;
  solo: boolean;
  toggleSolo: () => void;
}) {
  const { product } = channel;
  const player = useDemoPlayer(channel);
  const playing = player.status === "playing";
  const paused = player.status === "paused";
  const ready = playing || paused;
  const failed = player.status === "failed";
  const delayed = player.status === "delayed";
  return (
    <>
      <div className="demo-camera photo-panel relative isolate overflow-hidden">
        {failed ? (
          <div className="absolute inset-0 grid place-items-center">
            <Notice onRetry={player.retry}>영상을 재생할 수 없어요.</Notice>
          </div>
        ) : (
          <>
            <canvas
              aria-hidden
              ref={player.backdrop}
              width={34}
              height={60}
              className="absolute inset-0 size-full object-cover"
            />
            <video
              {...player.media}
              playsInline
              disablePictureInPicture
              disableRemotePlayback
              preload="metadata"
              aria-label={`${product.name} 모의 방송 영상`}
              className="absolute inset-0 size-full object-contain"
              poster={product.image}
            />
            {!playing && (
              <div className="absolute inset-0 grid place-items-center bg-gray-900/25">
                {player.status === "loading" ? (
                  <p
                    role="status"
                    className="rounded-full bg-gray-900/70 px-4 py-2 text-body-14 font-bold text-white"
                  >
                    방송 연결 중…
                  </p>
                ) : (
                  <button
                    type="button"
                    onClick={player.togglePlay}
                    className={`flex min-h-12 items-center gap-2 rounded-full bg-white px-5 text-body-15 font-bold photo-label shadow-sm ${FOCUS}`}
                  >
                    <PlayIcon className="size-5" />
                    {paused
                      ? "지금 방송으로"
                      : delayed
                        ? "다시 재생"
                        : "재생하기"}
                  </button>
                )}
              </div>
            )}
          </>
        )}
      </div>

      <div className="demo-toolbar flex items-start justify-between gap-1 text-white">
        <div className="min-w-0">
          <div className="inline-flex h-7 items-center overflow-hidden rounded-md bg-white text-caption-12 font-extrabold">
            <span className="flex h-full items-center gap-1 bg-signal px-2">
              <OnAirBars moving={playing} />
              모의 방송
            </span>
            {ready && (
              <span
                role="timer"
                aria-label="방송 경과 시간"
                className="px-2 font-bold text-gray-900 tabular-nums"
              >
                {elapsed(player.seconds * 1000)}
              </span>
            )}
          </div>
          <h1 className="demo-title mt-2 font-extrabold">
            원주허브이야기<span className="sr-only"> · {product.name}</span>
          </h1>
        </div>
        <div className="demo-controls flex shrink-0 items-center rounded-full bg-gray-900/65">
          {ready && (
            <>
              <button
                type="button"
                onClick={player.togglePlay}
                aria-label={playing ? "일시정지" : "지금 방송 보기"}
                className="grid size-11 place-items-center"
              >
                {playing ? (
                  <span aria-hidden className="h-3.5 w-2.5 border-x-[3px]" />
                ) : (
                  <PlayIcon className="size-5" />
                )}
              </button>
              <button
                type="button"
                onClick={player.toggleSound}
                className="min-h-11 px-1 text-caption-13 font-bold"
              >
                소리 {player.muted ? "켜기" : "끄기"}
              </button>
            </>
          )}
          <button
            type="button"
            className="grid size-11 place-items-center"
            onClick={toggleSolo}
            aria-pressed={solo}
            aria-label={solo ? "상품과 채팅 보기" : "영상만 보기"}
            title={solo ? "상품과 채팅 보기" : "영상만 보기"}
          >
            <span aria-hidden className="demo-expand" />
          </button>
          <Link
            to="/"
            className="demo-exit grid size-11 place-items-center"
            aria-label="방송 닫고 홈으로"
          >
            <CloseIcon className="size-5" />
          </Link>
        </div>
      </div>

      <div className="demo-purchase">
        <DemoLiveOffer
          product={product}
          topic={ready ? player.topic : undefined}
          hint={
            failed
              ? "다시 불러오거나 다른 방송을 선택해 주세요."
              : delayed
                ? "연결이 늦어지고 있어요. 다시 재생해 보세요."
                : "영상이 시작되면 상품을 볼 수 있어요."
          }
        />
      </div>
      <aside className="demo-chat min-h-0 min-w-0">
        <DemoChat channel={channel} playing={playing} />
      </aside>
    </>
  );
}
