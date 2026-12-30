import { useEffect, useRef, useState, type ReactNode } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../../api/broadcasts";
import { won } from "../../ui/format";
import {
  CloseIcon,
  NextIcon,
  PauseIcon,
  PlayIcon,
  PrevIcon,
} from "../../ui/icons";
import { demoChannels, previewVideo, type DemoChannel } from "../demoChannels";
import { OnAirBars } from "../OnAirBars";
import { BroadcastThumbnail } from "../Poster";
import { QuietVideo } from "../QuietVideo";
import { LiveStamp } from "../ShowCover";
import { FULL_LIST, SolidPlay, StageEnded } from "../StageParts";
import { covers } from "./covers";
import "./featured.css";

type Queue<T> = {
  channel: T;
  channels: T[];
  onPick: (channel: T) => void;
  onStep: (by: -1 | 1) => void;
  children: ReactNode;
};
type Props =
  | (Queue<DemoChannel> & {
      mode: "demo";
      paused: boolean;
      toggle: () => void;
      broken: boolean;
    })
  | (Queue<LiveBroadcast> & {
      mode: "live";
      outdated: boolean;
      ended: boolean;
    });

function room(channel: DemoChannel | LiveBroadcast) {
  return "headline" in channel
    ? `/demo/live/${channel.id}`
    : `/broadcasts/${channel.id}`;
}

/** 맨 위 방송과 오른쪽 목록. 상품 가격과 시청 주소는 같은 방송에서 가져온다. */
export function FeaturedShows(props: Props) {
  const { channel, channels, onStep } = props;
  const demo = props.mode === "demo";
  const ended = !demo && props.ended;
  const cover = demo ? covers[props.channel.id] : null;
  const { product } = channel;
  const [preview, setPreview] = useState(demo && !props.paused);
  const previewSwitch = useRef<HTMLButtonElement>(null);
  const touch = useRef<{ x: number; y: number } | null>(null);
  const close = () => {
    setPreview(false);
    previewSwitch.current?.focus({ preventScroll: true });
  };

  return (
    <section
      className="showcase"
      aria-label={demo ? "모의 방송" : "지금 방송 중"}
      data-channel={demo ? channel.id : "live"}
      onKeyDown={(event) => {
        if (event.key === "Escape" && preview) {
          close();
          return;
        }
        if (
          channels.length < 2 ||
          event.metaKey ||
          event.ctrlKey ||
          event.altKey
        )
          return;
        if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
        event.preventDefault();
        onStep(event.key === "ArrowRight" ? 1 : -1);
      }}
    >
      <div
        className="market-cover"
        data-preview={preview || !demo}
        onTouchStart={({ touches }) => {
          const p = touches[0];
          touch.current =
            touches.length === 1 ? { x: p.clientX, y: p.clientY } : null;
        }}
        onTouchEnd={({ changedTouches }) => {
          if (!touch.current || channels.length < 2) return;
          const dx = changedTouches[0].clientX - touch.current.x;
          const dy = changedTouches[0].clientY - touch.current.y;
          touch.current = null;
          if (Math.abs(dx) > 46 && Math.abs(dx) > Math.abs(dy) * 1.5)
            onStep(dx < 0 ? 1 : -1);
        }}
        onTouchCancel={() => {
          touch.current = null;
        }}
      >
        {ended ? (
          <StageEnded channel={props.channel} onNext={() => onStep(1)} />
        ) : (
          <>
            <div className="show-photo" id="show-photo">
              <Link
                className="show-enter"
                to={room(channel)}
                tabIndex={-1}
                aria-hidden
                viewTransition
              />
              {cover && !preview ? (
                <img
                  key={channel.id}
                  src={cover.photo}
                  alt=""
                  fetchPriority="high"
                />
              ) : (
                <div className="show-film salgu-preview" key={channel.id}>
                  {props.children}
                  {demo && props.broken && (
                    <p role="status">미리보기를 재생할 수 없어요</p>
                  )}
                  {demo && !props.broken && (
                    <button
                      type="button"
                      className="show-pause"
                      onClick={props.toggle}
                      aria-label={
                        props.paused ? "미리보기 재생" : "미리보기 멈춤"
                      }
                    >
                      {props.paused ? <PlayIcon /> : <PauseIcon />}
                    </button>
                  )}
                </div>
              )}
            </div>
            <div className="show-copy" aria-live="polite" aria-atomic="true">
              <div className="show-byline">
                {demo ? (
                  <>
                    <span className="show-demo">
                      <OnAirBars moving={!preview || !props.paused} />
                      모의 방송
                    </span>
                    <span>{props.channel.product.seller}</span>
                  </>
                ) : (
                  <>
                    <LiveStamp startedAt={props.channel.startedAt} />
                    <span>{props.channel.hostNickname}</span>
                  </>
                )}
              </div>
              <h2 key={channel.id}>
                {cover ? (
                  <>
                    {cover.title[0]}
                    <br />
                    <span>{cover.title[1]}</span>
                  </>
                ) : (
                  !demo && props.channel.title
                )}
              </h2>
              {product && (
                <p className="show-product">
                  <span title={product.name}>
                    {cover?.short ?? product.name}
                  </span>
                  <strong>{won(product.price)}</strong>
                </p>
              )}
              {!demo && props.outdated && (
                <small role="status">방송 목록을 새로 불러오지 못했어요</small>
              )}
            </div>
            <div className="show-actions">
              <Link viewTransition className="show-watch" to={room(channel)}>
                <SolidPlay />
                방송 보기
              </Link>
              {demo && (
                <button
                  className="show-switch"
                  type="button"
                  title={preview ? "미리보기 닫기" : "미리보기"}
                  aria-label={preview ? "미리보기 닫기" : "미리보기"}
                  aria-pressed={preview}
                  ref={previewSwitch}
                  aria-controls="show-photo"
                  onClick={() => {
                    if (!preview && props.paused) props.toggle();
                    setPreview(!preview);
                  }}
                >
                  {preview ? (
                    <CloseIcon />
                  ) : (
                    <svg
                      aria-hidden
                      viewBox="0 0 24 24"
                      width="21"
                      height="21"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="1.7"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                    >
                      <rect
                        x="1.7"
                        y="4.2"
                        width="20.6"
                        height="15.6"
                        rx="4.2"
                      />
                      <path
                        stroke="none"
                        fill="currentColor"
                        d="M10 8.9q0-1 1-.45l4.5 2.94q.9.61 0 1.22L11 15.55q-1 .55-1-.45Z"
                      />
                    </svg>
                  )}
                  {preview ? "미리보기 닫기" : "미리보기"}
                </button>
              )}
            </div>
          </>
        )}
        {demo && !preview && (
          <svg
            className="show-lines"
            aria-hidden
            viewBox="0 0 65 58"
            fill="none"
            stroke="white"
            strokeWidth="5.5"
            strokeLinecap="round"
          >
            <path d="M53.7 26c-1-6.5-2.5-14.4-5.7-21.7M34 35.8C26 27.4 19 22 12.5 19.8M26 51.3c-6-1-15-1-22-.4" />
          </svg>
        )}
      </div>
      <Lineup {...props} preview={preview} />
    </section>
  );
}

function Lineup(props: Props & { preview: boolean }) {
  const list = useRef<HTMLUListElement>(null);
  const [hovered, setHovered] = useState<DemoChannel>();
  const { channels, channel } = props;
  const demo = props.mode === "demo";
  const extras = !demo && channels.length < FULL_LIST;
  const index = channels.findIndex((entry) => entry.id === channel.id);

  useEffect(() => {
    const box = list.current;
    const item = box?.querySelector<HTMLElement>("[aria-current]");
    if (!box || !item) return;
    if (box.contains(document.activeElement))
      item.focus({ preventScroll: true });
    // 방송을 바꿀 때 페이지는 고정하고 목록 안에서만 움직인다.
    const reveal = () => {
      const x = item.offsetLeft,
        y = item.offsetTop;
      if (
        x < box.scrollLeft ||
        x + item.offsetWidth > box.scrollLeft + box.clientWidth
      )
        box.scrollLeft = x - (box.clientWidth - item.offsetWidth) / 2;
      if (
        y < box.scrollTop ||
        y + item.offsetHeight > box.scrollTop + box.clientHeight
      )
        box.scrollTop = y - (box.clientHeight - item.offsetHeight) / 2;
    };
    reveal();
    const observer = new ResizeObserver(reveal);
    observer.observe(box);
    return () => observer.disconnect();
  }, [channel.id, index]);

  function renderEntry(entry: DemoChannel | LiveBroadcast) {
    const selected = channel.id === entry.id;
    const sample = "headline" in entry;

    const extra = !demo && sample;
    const label = sample ? entry.product.seller : entry.hostNickname;
    const title = sample ? covers[entry.id].short : entry.title;
    return (
      <li
        key={entry.id}
        onPointerEnter={(event) => {
          if (
            demo &&
            !props.preview &&
            !props.paused &&
            sample &&
            event.pointerType === "mouse" &&
            matchMedia(
              "(hover:hover) and (prefers-reduced-motion:no-preference)",
            ).matches
          )
            setHovered(entry);
        }}
        onPointerLeave={() => setHovered(undefined)}
      >
        <Link
          to={room(entry)}
          aria-current={selected || undefined}
          viewTransition={selected}
          onClick={(event) => {
            if (
              selected ||
              extra ||
              event.button !== 0 ||
              event.ctrlKey ||
              event.metaKey ||
              event.shiftKey ||
              event.altKey
            )
              return;
            // 아래에 놓인 목록은 곧바로 입장하되 뒤로 왔을 때의 선택은 기억한다.
            if (matchMedia("(width >= 62rem)").matches) event.preventDefault();
            if (props.mode === "demo" && sample) props.onPick(entry);
            if (props.mode === "live" && !sample) props.onPick(entry);
          }}
        >
          <span className="show-thumb">
            {sample ? (
              <>
                <img data-art={entry.id} src={covers[entry.id].photo} alt="" />
                {!props.preview && hovered === entry && (
                  <HoverPreview channel={entry} />
                )}
              </>
            ) : (
              <BroadcastThumbnail
                image={entry.product?.imageUrl}
                className="size-full"
              />
            )}
          </span>
          <span className="show-detail">
            <small>{extra ? "모의 방송" : label}</small>
            <b title={title}>
              {sample && !extra ? (
                <>
                  <span>{title}</span>
                  <span className="show-compact">
                    {covers[entry.id].compact}
                  </span>
                </>
              ) : (
                title
              )}
            </b>
            {entry.product && <strong>{won(entry.product.price)}</strong>}
          </span>
          <span className="show-mark">
            {selected ? (
              <OnAirBars moving={!demo || !props.paused} />
            ) : (
              <SolidPlay />
            )}
          </span>
        </Link>
      </li>
    );
  }

  return (
    <div
      className="show-guide"
      data-split={extras ? channels.length : undefined}
    >
      <div className="show-heading">
        <h2>{demo ? "추천 모의 방송" : "지금 방송 중"}</h2>
        {channels.length > 1 && index >= 0 && (
          <div className="show-controls">
            <span aria-hidden>
              <b>{index + 1}</b> / {channels.length}
            </span>
            <button
              type="button"
              aria-label="이전 방송 미리보기"
              onClick={() => props.onStep(-1)}
            >
              <PrevIcon />
            </button>
            <button
              type="button"
              aria-label="다음 방송 미리보기"
              onClick={() => props.onStep(1)}
            >
              <NextIcon />
            </button>
          </div>
        )}
      </div>
      <ul
        className={extras ? "show-live-list" : undefined}
        aria-label={demo ? "모의 방송 목록" : "방송 목록"}
        ref={list}
      >
        {channels.map(renderEntry)}
      </ul>
      {extras && (
        <>
          <h3 className="show-extra-title">모의 방송</h3>
          <ul className="show-extras" aria-label="모의 방송 목록">
            {demoChannels.map(renderEntry)}
          </ul>
        </>
      )}
    </div>
  );
}

/** 스쳐 지나갈 때는 영상 파일을 받지 않는다. 잠깐 머무른 방송만 소리 없이 재생한다. */
function HoverPreview({ channel }: { channel: DemoChannel }) {
  const [playing, setPlaying] = useState(false);
  useEffect(() => {
    const timer = window.setTimeout(() => setPlaying(true), 420);
    return () => window.clearTimeout(timer);
  }, []);
  if (!playing) return null;
  return (
    <QuietVideo
      className="object-cover"
      src={previewVideo(channel)}
      paused={false}
      setPaused={(paused) => setPlaying(!paused)}
      onEnded={() => setPlaying(false)}
    />
  );
}
