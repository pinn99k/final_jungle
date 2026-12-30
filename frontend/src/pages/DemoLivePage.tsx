import { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { DemoLiveOffer } from "../broadcast/DemoPurchase";
import { type DemoChannel, demoChannels } from "../broadcast/demoChannels";
import { ChatOverlayControls } from "../broadcast/ChatOverlayControls";
import { useChatOverlay } from "../broadcast/useChatOverlay";
import { DemoChat } from "../broadcast/DemoChat";
import { OnAirBars } from "../broadcast/OnAirBars";
import { demoPalette } from "../broadcast/demoPalette";
import { covers } from "../broadcast/home/covers";
import { useDemoPlayer } from "../broadcast/useDemoPlayer";
import { elapsed, won } from "../ui/format";
import {
  CloseIcon,
  CollapseIcon,
  ExpandIcon,
  PauseIcon,
  PlayIcon,
  SpeakerIcon,
  SpeakerMutedIcon,
} from "../ui/icons";
import { FOCUS, Missing, Notice } from "../ui/parts";
import "./demoLive.css";

export function DemoLivePage() {
  const { channelId } = useParams();
  const channel = demoChannels.find(({ id }) => id === channelId);
  const [solo, setSolo] = useState(false);
  const chat = useChatOverlay("(min-width: 56rem) and (min-height: 24rem)");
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
      data-chat-side={chat.active ? chat.settings.side : undefined}
      style={chat.style}
      className="demo-room relative isolate grid h-full min-h-0"
    >
      <Stream
        key={channel.id}
        channel={channel}
        chat={chat}
        solo={solo}
        toggleSolo={() => setSolo(!solo)}
      />
      <nav
        aria-label="모의 방송 전환"
        className="demo-channels grid grid-cols-4 gap-2"
      >
        {demoChannels.map((other) => (
          <Link
            key={other.id}
            replace
            to={`/demo/live/${other.id}`}
            data-palette={demoPalette(other.product)}
            aria-current={other === channel ? "page" : undefined}
            aria-label={`${other.name} 모의 방송`}
            title={other.headline}
            className={`demo-switch flex min-h-11 min-w-0 items-center justify-center gap-1.5 rounded-xl text-body-14 font-bold motion-safe:transition-colors ${FOCUS}`}
          >
            <img
              src={covers[other.id].photo}
              alt=""
              className="size-8 rounded-lg object-cover object-[85%_center]"
            />
            <span className="flex items-center gap-1">
              {other === channel && (
                <span className="demo-selected size-1.5 rounded-full bg-current" />
              )}
              {other.name}
            </span>
            <span className="demo-price text-caption-13 font-semibold tabular-nums">
              {won(other.product.price)}
            </span>
          </Link>
        ))}
      </nav>
    </section>
  );
}

function Stream({
  channel,
  chat,
  solo,
  toggleSolo,
}: {
  channel: DemoChannel;
  chat: ReturnType<typeof useChatOverlay>;
  solo: boolean;
  toggleSolo: () => void;
}) {
  const player = useDemoPlayer(channel);
  const { product, topic } = player.offer;
  const wide = !!channel.own;
  const playing = player.status === "playing";
  const paused = player.status === "paused";
  const ready = playing || paused;
  const failed = player.status === "failed";
  const delayed = player.status === "delayed";
  const soundLabel = player.muted ? "소리 켜기" : "소리 끄기";
  const expandLabel = chat.active
    ? solo
      ? "기본 화면으로"
      : "영상 크게 보기"
    : solo
      ? "상품과 채팅 보기"
      : "영상만 보기";
  const playLabel = playing ? "일시정지" : "지금 방송 보기";
  return (
    <>
      <div
        data-wide={wide}
        className="demo-camera big-screen relative isolate overflow-hidden"
      >
        {!wide && <img src={product.image} alt="" className="demo-backdrop" />}
        {!failed && (
          <>
            <video
              {...player.media}
              playsInline
              disablePictureInPicture
              disableRemotePlayback
              preload="metadata"
              aria-label={`${channel.name} 모의 방송 영상`}
              className="absolute inset-0 size-full object-contain"
              poster={wide ? undefined : product.image}
            />
            {!playing && <div className="absolute inset-0 bg-gray-900/40" />}
          </>
        )}
      </div>
      {!playing && (
        <div
          className="demo-prompt place-self-center"
          data-failed={failed || undefined}
        >
          {failed ? (
            <Notice onRetry={player.retry}>
              <span role="alert" className="font-bold text-gray-900">
                영상을 재생할 수 없어요.
              </span>
            </Notice>
          ) : player.status === "loading" ? (
            <p
              role="status"
              className="flex items-center gap-2 rounded-full bg-gray-900/75 px-4 py-2 text-body-14 font-bold text-white"
            >
              <span
                aria-hidden
                className="size-4 rounded-full border-2 border-white/40 border-t-white motion-safe:animate-spin"
              />{" "}
              방송에 연결하고 있어요
            </p>
          ) : (
            <button
              type="button"
              onClick={player.togglePlay}
              className={`flex min-h-12 items-center gap-2 rounded-full bg-white px-5 text-body-15 font-bold photo-label shadow-sm ${FOCUS}`}
            >
              <PlayIcon className="size-5" />
              {paused ? "지금 방송으로" : delayed ? "다시 재생" : "재생하기"}
            </button>
          )}
        </div>
      )}

      <div className="demo-toolbar flex items-start justify-between gap-1 text-white">
        <div className="demo-identity min-w-0">
          <div className="demo-stamp inline-flex h-7 items-center overflow-hidden whitespace-nowrap rounded-md bg-white text-caption-12 font-extrabold">
            <span className="flex h-full items-center gap-1 bg-signal px-2 text-white">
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
          <h1 className="demo-title text-body-14 font-extrabold">
            <span className="demo-headline">{channel.headline}</span>
            <span className="demo-seller">{product.seller}</span>
            <span className="sr-only"> · {product.name}</span>
          </h1>
        </div>
        <div className="demo-controls flex shrink-0 items-center rounded-full bg-gray-900/75">
          {ready && (
            <>
              <button
                type="button"
                onClick={player.togglePlay}
                aria-label={playLabel}
                title={playLabel}
                className="grid size-11 place-items-center"
              >
                {playing ? (
                  <PauseIcon className="size-5" />
                ) : (
                  <PlayIcon className="size-5" />
                )}
              </button>
              <button
                type="button"
                onClick={player.toggleSound}
                title={soundLabel}
                className="flex min-h-11 min-w-11 items-center justify-center gap-1.5 px-2 text-caption-13 font-bold"
              >
                {player.muted ? (
                  <SpeakerMutedIcon className="size-5" />
                ) : (
                  <SpeakerIcon className="size-5" />
                )}
                <span className="max-[380px]:sr-only max-sm:landscape:sr-only">
                  {soundLabel}
                </span>
              </button>
            </>
          )}
          {chat.wide && <ChatOverlayControls chat={chat} />}
          <button
            type="button"
            className="grid size-11 place-items-center"
            onClick={toggleSolo}
            aria-pressed={solo}
            aria-label={expandLabel}
            title={expandLabel}
          >
            {solo ? (
              <CollapseIcon className="size-5" />
            ) : (
              <ExpandIcon className="size-5" />
            )}
          </button>
          <Link
            to="/"
            className="demo-exit grid size-11 place-items-center"
            aria-label="방송 닫고 홈으로"
            title="방송 닫고 홈으로"
          >
            <CloseIcon className="size-5" />
          </Link>
        </div>
      </div>

      <div className="demo-purchase">
        <DemoLiveOffer
          product={product}
          topic={ready ? topic : undefined}
          paused={paused}
          hint={
            failed
              ? "영상을 다시 불러오면 상품을 볼 수 있어요."
              : delayed
                ? "연결이 늦어지고 있어요. 다시 재생해 보세요."
                : "영상이 시작되면 상품을 볼 수 있어요."
          }
        />
      </div>
      <aside
        className={`demo-chat min-h-0 min-w-0 ${chat.active ? "screen-chat" : ""}`}
        aria-label="모의 채팅"
      >
        <DemoChat
          channel={channel}
          playing={playing}
          overlaySize={chat.active ? chat.settings.size : undefined}
        />
      </aside>
    </>
  );
}
