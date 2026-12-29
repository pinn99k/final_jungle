import { useEffect, useRef, useState } from "react";
import { Link, useViewTransitionState } from "react-router";
import { comma, won } from "../ui/format";
import { PlayIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { type DemoChannel, demoChannels, previewVideo } from "./demoChannels";
import { OnAirBars } from "./OnAirBars";
import { PreviewToggle } from "./PreviewToggle";
import { QuietVideo } from "./QuietVideo";
import storefront from "./salgu.webp";
import { StageFrame, StagePanel } from "./StageParts";
import { usePreviewPaused } from "./usePreviewPaused";

/** 켜진 방송이 없을 때의 큰 자리. 세로로 찍은 녹화본 세 편을 자르거나 늘리지 않고 나란히 세운다. */
export function DemoStage() {
  const [paused, setPaused] = usePreviewPaused();
  const [turn, setTurn] = useState(demoChannels[0]);
  const [broken, setBroken] = useState<DemoChannel[]>([]);
  const row = useRef<HTMLUListElement>(null);
  const [inView, setInView] = useState(demoChannels);
  // 휴대폰은 옆으로 넘겨야 보이는 카드가 있다. 가려진 예고편은 끝나지 않아 차례가 거기서 멈춘다.
  useEffect(() => {
    if (!row.current) return;
    const cards = [...row.current.children];
    const shown = new Set<Element>();
    const observer = new IntersectionObserver(
      (entries) => {
        for (const { target, intersectionRatio } of entries) {
          if (intersectionRatio >= 0.5) shown.add(target);
          else shown.delete(target);
        }
        setInView(demoChannels.filter((_, at) => shown.has(cards[at])));
      },
      { root: row.current, threshold: 0.5 },
    );
    for (const card of cards) observer.observe(card);
    return () => observer.disconnect();
  }, []);
  // 옆에 가려진 예고편과 못 튼 예고편은 차례에서 뺀다.
  const playable = inView.filter((channel) => !broken.includes(channel));
  const now = playable.includes(turn) ? turn : playable[0];
  const next = playable[(playable.indexOf(now) + 1) % playable.length];

  return (
    <section aria-labelledby="demo-stage">
      <h2 id="demo-stage" className="sr-only">
        모의 방송
      </h2>
      <StageFrame>
        <div className="relative">
          {/* 큰 방송 하나를 보일 때와 높이를 맞춘다. */}
          <span aria-hidden="true" className="stage-screen block" />
          <span aria-hidden="true" className="block h-20" />
          <ul
            ref={row}
            className="stage-demos absolute inset-0 flex snap-x scroll-px-4 gap-2 overflow-x-auto overscroll-x-contain max-md:px-4 max-md:pt-4 md:gap-4"
          >
            {demoChannels.map((channel) => (
              <li
                key={channel.id}
                className="h-full min-w-0 shrink-0 basis-[62%] snap-start min-[480px]:flex-1"
              >
                <Card
                  channel={channel}
                  playing={!paused && channel === now}
                  onTurn={() => setTurn(channel)}
                  setPaused={setPaused}
                  onEnded={
                    playable.length > 1 ? () => setTurn(next) : undefined
                  }
                  onFailed={() => setBroken((all) => [...all, channel])}
                />
              </li>
            ))}
          </ul>
        </div>
        <StagePanel
          title="살구 라이브"
          count={comma(demoChannels.length)}
          note="녹화 영상으로 진행해요"
        >
          <Resting paused={paused} setPaused={setPaused} />
        </StagePanel>
      </StageFrame>
    </section>
  );
}

function Card({
  channel,
  playing,
  onTurn,
  setPaused,
  onEnded,
  onFailed,
}: {
  channel: DemoChannel;
  playing: boolean;
  onTurn: () => void;
  setPaused: (paused: boolean) => void;
  onEnded?: () => void;
  onFailed: () => void;
}) {
  const { id, headline, product } = channel;
  const to = `/demo/live/${id}`;
  // 고른 하나만 커지며 방송 화면이 된다.
  const entering = useViewTransitionState(to);
  return (
    <Link
      to={to}
      viewTransition
      onPointerEnter={onTurn}
      onFocus={onTurn}
      className={`group flex h-full flex-col overflow-hidden rounded-2xl bg-white ring-1 ring-gray-200 ring-inset ${FOCUS}`}
    >
      <span
        className={`relative block min-h-0 flex-1 overflow-hidden rounded-t-2xl bg-brand-100 ${entering ? "big-screen" : ""}`}
      >
        <img
          src={product.image}
          alt=""
          className="absolute inset-0 size-full object-cover"
        />
        {playing && (
          <QuietVideo
            src={previewVideo(channel)}
            paused={false}
            setPaused={setPaused}
            onEnded={onEnded}
            onFailed={onFailed}
            className="object-cover"
          />
        )}
        <span className="absolute top-3 left-3 rounded-md bg-white px-2 text-caption-12 leading-6 font-bold text-brand-600">
          모의 방송
        </span>
        <span className="absolute right-3 bottom-3 grid size-11 place-items-center rounded-full bg-action group-hover:bg-action-strong motion-safe:transition-colors">
          {playing ? <OnAirBars /> : <PlayIcon className="size-5" />}
        </span>
      </span>
      <span className="flex h-28 shrink-0 flex-col p-4">
        <b
          title={headline}
          className="truncate text-title-16 font-extrabold xl:text-heading-20"
        >
          {headline}
        </b>
        <span className="truncate text-body-14 text-gray-500">
          {product.name}
        </span>
        <b className="mt-auto text-title-16 font-extrabold tabular-nums">
          {won(product.price)}
        </b>
      </span>
    </Link>
  );
}

/** 실제 방송이 없다는 것을 알리고 상품으로 가는 길을 준다. */
function Resting({
  paused,
  setPaused,
}: {
  paused: boolean;
  setPaused: (paused: boolean) => void;
}) {
  return (
    <div className="flex flex-col lg:flex-1 lg:px-2">
      <img
        src={storefront}
        width="1440"
        height="864"
        alt=""
        className="hidden lg:my-auto lg:block"
      />
      <p className="text-body-14 font-bold break-keep md:text-title-16 lg:text-heading-20 lg:font-extrabold">
        말하듯 찾고, 라이브로 만나요
      </p>
      <p className="text-caption-13 font-medium break-keep text-gray-500 lg:mt-1 lg:text-body-14">
        실시간 방송은 잠시 쉬고 있어요.
      </p>
      <div className="mt-3 flex gap-2 lg:mt-5 lg:flex-col">
        <Link
          to="/categories"
          className={`inline-flex min-h-11 flex-1 items-center justify-center rounded-xl bg-white px-4 text-body-14 font-bold text-brand-600 ring-1 ring-gray-200 ring-inset hover:bg-brand-100 motion-safe:transition-colors lg:min-h-12 lg:flex-none ${FOCUS}`}
        >
          전체 상품 보기
        </Link>
        <PreviewToggle
          paused={paused}
          setPaused={setPaused}
          className="justify-center hover:bg-brand-100"
        />
      </div>
    </div>
  );
}
