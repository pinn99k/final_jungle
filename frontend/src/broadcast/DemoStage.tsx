import { type MouseEvent, useState } from "react";
import { Link } from "react-router";
import { comma } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { type DemoChannel, demoChannels, previewVideo } from "./demoChannels";
import { PreviewToggle } from "./PreviewToggle";
import { QuietVideo } from "./QuietVideo";
import storefront from "./salgu.webp";
import {
  BESIDE,
  EnterMark,
  STAGE_CARD,
  STAGE_ROW,
  StageArrows,
  StageFrame,
  StagePanel,
  StageProduct,
  StageRow,
  StageScreen,
} from "./StageParts";
import { usePreviewPaused } from "./usePreviewPaused";

/** 들어갔다 뒤로 오거나 방송이 켜졌다 꺼져도 고른 것이 그대로 크게 있게 한다. */
let lastBig = demoChannels[0];

/** 켜진 방송이 없을 때의 큰 자리. 실제 방송과 같은 틀에서 모의 방송을 고른다. */
export function DemoStage() {
  const [big, setBig] = useState(lastBig);
  const [paused, setPaused] = usePreviewPaused();
  const [broken, setBroken] = useState(false);
  const pick = (channel: DemoChannel) => {
    lastBig = channel;
    setBig(channel);
    setBroken(false);
  };
  const shape = big.own ? "stage-wide" : "stage-tall";
  const step = (by: number) => {
    const next = demoChannels.indexOf(big) + by + demoChannels.length;
    pick(demoChannels[next % demoChannels.length]);
  };
  return (
    <section aria-labelledby="demo-stage">
      <h2 id="demo-stage" className="sr-only">
        모의 방송
      </h2>
      <StageFrame>
        <div className="relative">
          <Link
            to={`/demo/live/${big.id}`}
            viewTransition
            className={`group ${STAGE_CARD} max-md:focus-visible:-outline-offset-2! ${FOCUS}`}
          >
            <StageScreen
              title={big.headline}
              badge={
                <span className="absolute top-4 left-4 rounded-md bg-white px-2 text-caption-12 leading-6 font-bold text-brand-600 md:top-6 md:left-7">
                  모의 방송
                </span>
              }
            >
              {/* 가로로 찍은 방송은 실제 방송처럼 자리를 다 채운다. */}
              <span className={big.own ? undefined : "stage-side"}>
                <img
                  src={big.own?.still ?? big.product.image}
                  alt=""
                  className={`${shape} absolute inset-0 size-full object-cover`}
                />
                <QuietVideo
                  key={big.id}
                  src={previewVideo(big)}
                  paused={paused}
                  setPaused={setPaused}
                  onFailed={() => setBroken(true)}
                  className={shape}
                />
              </span>
            </StageScreen>
            <StageProduct product={big.product} image={big.product.image}>
              <EnterMark />
            </StageProduct>
          </Link>
          <span role="status" className="sr-only">
            {comma(demoChannels.length)}개 중{" "}
            {comma(demoChannels.indexOf(big) + 1)}번째 모의 방송, {big.headline}
          </span>
          <StageArrows
            labels={["이전 모의 방송 미리보기", "다음 모의 방송 미리보기"]}
            onStep={step}
          />
          {!broken && (
            <PreviewToggle
              paused={paused}
              setPaused={setPaused}
              className="absolute top-2 right-2 bg-white/95 hover:bg-white min-[30rem]:top-auto min-[30rem]:bottom-24 md:right-4"
            />
          )}
        </div>
        <StagePanel
          title="살구 라이브"
          count={comma(demoChannels.length)}
          note="녹화 영상으로 진행해요"
          label="모의 방송 목록"
        >
          {demoChannels.map((channel) => (
            <li
              key={channel.id}
              className={`shrink-0 snap-start max-lg:w-70 max-lg:max-w-[85%] ${channel === big ? "max-lg:hidden" : ""}`}
            >
              <Row
                channel={channel}
                isBig={channel === big}
                onPick={() => pick(channel)}
              />
            </li>
          ))}
          <Resting />
        </StagePanel>
      </StageFrame>
    </section>
  );
}

/** 실제 방송의 목록과 같게, 컴퓨터에서는 먼저 크게 보고 휴대폰에서는 바로 들어간다. */
function Row({
  channel,
  isBig,
  onPick,
}: {
  channel: DemoChannel;
  isBig: boolean;
  onPick: () => void;
}) {
  const pick = (event: MouseEvent) => {
    const newTab = event.ctrlKey || event.metaKey || event.shiftKey;
    if (isBig || newTab || !matchMedia(BESIDE).matches) return;
    event.preventDefault();
    onPick();
  };
  return (
    <Link
      to={`/demo/live/${channel.id}`}
      viewTransition={isBig}
      onClick={pick}
      aria-current={isBig || undefined}
      className={STAGE_ROW}
    >
      <StageRow
        image={channel.product.image}
        title={channel.headline}
        byline={channel.product.name}
        price={channel.product.price}
      />
      <span className="sr-only max-lg:hidden">
        {isBig ? "모의 방송 보기" : "모의 방송 미리보기"}
      </span>
    </Link>
  );
}

/** 실제 방송이 없다는 것을 알리고 상품으로 가는 길을 준다. 휴대폰에서는 목록의 끝에 놓아 높이를 늘리지 않고, 목록이 꽉 차는 폭(lg)에서는 뺀다. */
function Resting() {
  return (
    <li className="flex shrink-0 snap-start items-center gap-3 max-lg:h-20 max-lg:rounded-xl max-lg:bg-white max-lg:px-3 lg:mt-auto lg:flex-wrap lg:px-2 lg:max-xl:hidden">
      <img
        src={storefront}
        width="1440"
        height="864"
        alt=""
        className="hidden w-20 xl:block"
      />
      <div className="flex-1 max-lg:whitespace-nowrap">
        <p className="text-body-14 font-bold break-keep">
          말하듯 찾고, 라이브로 만나요
        </p>
        <p className="text-caption-13 font-medium break-keep text-gray-500">
          실시간 방송은 잠시 쉬고 있어요.
        </p>
      </div>
      <Link
        to="/categories"
        className={`inline-flex min-h-11 shrink-0 items-center justify-center rounded-xl bg-white px-4 text-body-14 font-bold text-brand-600 hover:bg-brand-100 max-lg:bg-brand-50 motion-safe:transition-colors focus-visible:-outline-offset-2! lg:w-full ${FOCUS}`}
      >
        전체 상품 보기
      </Link>
    </li>
  );
}
