import { useNow } from "../ui/useNow";
import { ReplaySeek } from "./ReplaySeek";
import { useReplayHold } from "./useReplayHold";
import { type ReactNode, useRef } from "react";
import { usePlayback, type PlayerProps } from "./usePlayback";
import { elapsed } from "../ui/format";
import {
  PauseIcon,
  PlayIcon,
  ProductsIcon,
  SpeakerIcon,
  SpeakerMutedIcon,
} from "../ui/icons";
import { ChaptersIcon, ChatIcon } from "./BroadcastIcons";
import { PlayerIcon } from "./PlayerIcons";
import { PlayerSettings } from "./PlayerSettings";
import "./player.css";

function Tool({
  label,
  onClick,
  children,
  className = "",
}: {
  label: string;
  onClick: () => void;
  children: ReactNode;
  className?: string;
}) {
  return (
    <button
      className={"player-tool " + className}
      type="button"
      title={label}
      aria-label={label}
      onClick={onClick}
    >
      {children}
    </button>
  );
}

export function PlayerControls(props: PlayerProps) {
  const { layout, video, player, replay, state, muted, onMute, reload } = props;
  const { full, wide, panel, selectPanel, volume, toggleFull, toggleWide } =
    layout;
  const {
    ready,
    paused,
    time,
    pip,
    small,
    canAdjust,
    hidden,
    locked,
    setLock,
    feedback,
    wake,
    play,
    seek,
    skip,
    adjust,
    picture,
    onSurface,
  } = usePlayback(props);
  const settings = useRef<HTMLDialogElement>(null);
  const muteLabel = muted ? "소리 켜기" : "소리 끄기";
  const { fast, surface } = useReplayHold(props, locked || paused, onSurface);
  const { guide } = layout;
  const now = useNow(guide && layout.isLive ? 1000 : false);
  const lag =
    guide && layout.isLive && guide.startedAt
      ? now -
        Date.parse(guide.startedAt) -
        guide.offsetMs -
        time.position * 1000
      : 0;
  const tabs = [
    ...(layout.isLive
      ? [{ name: "chat", label: "채팅", icon: <ChatIcon /> } as const]
      : []),
    {
      name: "products",
      label: "상품",
      icon: <ProductsIcon className="size-5" />,
    } as const,
    ...(layout.hasTimeline
      ? [
          {
            name: "timeline",
            label: "타임라인",
            icon: <ChaptersIcon />,
          } as const,
        ]
      : []),
  ];
  return (
    <div
      className="player-controls"
      data-rest={hidden || undefined}
      data-locked={locked || undefined}
      data-paused={paused || undefined}
      onPointerMove={(e) => {
        if (e.pointerType === "mouse") wake();
      }}
      onFocus={wake}
      onPointerDownCapture={(e) => {
        if (e.pointerType === "mouse") wake();
      }}
    >
      {locked ? (
        <Tool
          label="화면 잠금 해제"
          className="player-unlock"
          onClick={() => setLock(false)}
        >
          <PlayerIcon name="unlock" />
          잠금 해제
        </Tool>
      ) : (
        <>
          {ready && <div className="player-surface" aria-hidden {...surface} />}
          {fast && <span className="player-feedback">2배속</span>}
          {!fast && (feedback || (!replay && paused && ready)) && (
            <span role="status" className="player-feedback">
              {feedback || "재생하면 지금 방송으로 돌아가요"}
            </span>
          )}
          {full && (
            <div className="player-panels">
              {panel ? (
                <Tool label="패널 닫기" onClick={() => selectPanel()}>
                  <PlayerIcon name="close" />
                  닫기
                </Tool>
              ) : (
                tabs.map(({ name, label, icon }) => (
                  <Tool
                    key={name}
                    label={label + " 열기"}
                    onClick={() => selectPanel(name)}
                  >
                    {icon}
                    <span>{label}</span>
                  </Tool>
                ))
              )}
            </div>
          )}
          {replay && ready && guide?.undo && (
            <button
              type="button"
              onClick={guide.undo.go}
              className="return-stamp absolute left-2 top-9 z-[5] min-h-11 rounded-full bg-video/85 px-3 text-caption-13 text-white pointer-events-auto"
            >
              ↶ {elapsed(guide.undo.at)}로 돌아가기
            </button>
          )}
          <div className="player-bar">
            {replay && ready && time.duration > 0 && (
              <ReplaySeek guide={guide} time={time} seek={seek} />
            )}
            <div className="player-row">
              {ready && (
                <>
                  <Tool label={paused ? "재생" : "일시정지"} onClick={play}>
                    {paused ? (
                      <PlayIcon className="size-6" />
                    ) : (
                      <PauseIcon className="size-6" />
                    )}
                  </Tool>
                  {replay && time.duration > 0 && (
                    <>
                      <Tool
                        className="player-skip"
                        label="10초 뒤로"
                        onClick={() => skip(-10)}
                      >
                        <PlayerIcon name="backward" />
                      </Tool>
                      <Tool
                        className="player-skip"
                        label="10초 앞으로"
                        onClick={() => skip(10)}
                      >
                        <PlayerIcon name="forward" />
                      </Tool>
                    </>
                  )}
                  <Tool label={muteLabel} onClick={() => onMute(!muted)}>
                    {muted ? (
                      <SpeakerMutedIcon className="size-6" />
                    ) : (
                      <SpeakerIcon className="size-6" />
                    )}
                  </Tool>
                  {canAdjust && (
                    <input
                      aria-label="음량"
                      className="player-volume"
                      type="range"
                      min={0}
                      max={100}
                      value={muted ? 0 : Math.round(volume * 100)}
                      onChange={(e) => adjust(e.target.valueAsNumber / 100)}
                    />
                  )}
                  {!replay && (
                    <Tool
                      label="실시간으로 이동"
                      className="player-live"
                      onClick={reload}
                    >
                      <span className={paused ? "bg-gray-300" : "bg-signal"} />
                      LIVE
                    </Tool>
                  )}
                </>
              )}
              {state === "waiting" && (
                <Tool label="영상 새로고침" onClick={reload}>
                  <PlayerIcon name="refresh" />
                </Tool>
              )}
              <span className="min-w-0 flex-1 truncate text-center text-caption-12 text-brand-400">
                {lag > 0 && "LIVE −" + elapsed(lag)}
              </span>
              {full && (
                <Tool
                  label="화면 잠금"
                  onClick={() => {
                    selectPanel();
                    setLock(true);
                  }}
                >
                  <PlayerIcon name="lock" />
                </Tool>
              )}
              {ready && pip && (
                <Tool
                  label={small ? "작은 창 닫기" : "작은 창으로 보기"}
                  className="player-pip"
                  onClick={picture}
                >
                  <PlayerIcon name="pip" />
                </Tool>
              )}
              <Tool
                label="재생 설정"
                onClick={() => settings.current?.showModal()}
              >
                <PlayerIcon name="settings" />
              </Tool>
              {!full && layout.canWiden && (
                <Tool
                  label={wide ? "기본 보기" : "넓게 보기"}
                  className="player-wide"
                  onClick={toggleWide}
                >
                  <PlayerIcon name={wide ? "normal" : "wide"} />
                </Tool>
              )}
              <Tool
                label={full ? "전체 화면 종료" : "전체 화면"}
                onClick={toggleFull}
              >
                <PlayerIcon name={full ? "shrink" : "full"} />
              </Tool>
            </div>
          </div>
          <PlayerSettings
            ref={settings}
            id={layout.id}
            player={player}
            video={video}
            ready={ready}
            replay={replay}
            reload={reload}
            pip={pip}
            small={small}
            picture={picture}
            volume={muted ? 0 : volume}
            adjust={canAdjust ? adjust : undefined}
          />
        </>
      )}
    </div>
  );
}
