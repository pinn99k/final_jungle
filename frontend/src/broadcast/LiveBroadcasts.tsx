import type { PointerEvent } from "react";
import { Link } from "react-router";
import { NextIcon } from "../ui/icons";
import { FOCUS, Notice } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { SignalRings } from "./SignalRings";
import { DemoLineup } from "./DemoLineup";
import { LiveStage } from "./LiveStage";
import { LIVE_HEIGHT } from "./liveHeight";
import { useLiveBroadcasts } from "./useLiveBroadcasts";
import storefront from "./salgu.webp";
import "./showcase.css";

export function LiveBroadcasts() {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();

  if (broadcasts?.length === 0 && !error) {
    return (
      <>
        <DemoLineup key="demo-lineup" preview featured />
        <Intermission />
      </>
    );
  }

  return (
    <>
      <section aria-labelledby="live-broadcasts">
        <h2 id="live-broadcasts" className="sr-only">
          방송 중
        </h2>
        {broadcasts?.length ? (
          <LiveStage broadcasts={broadcasts} outdated={error !== null} />
        ) : (
          <div
            className={`${LIVE_HEIGHT} flex items-center justify-center rounded-2xl bg-gray-50`}
          >
            {error ? (
              <Notice onRetry={refetch}>
                <b
                  role="status"
                  className="mb-1 block text-title-16 text-gray-900"
                >
                  방송 목록을 불러오지 못했어요
                </b>
                {error.message}
              </Notice>
            ) : (
              <p
                role="status"
                className="flex items-center gap-3 text-body-15 font-semibold text-brand-600"
              >
                <span className="size-5 rounded-full border-2 border-gray-200 border-t-brand-600 motion-safe:animate-spin" />
                방송을 불러오고 있어요
              </p>
            )}
          </div>
        )}
      </section>
      <DemoLineup key="demo-lineup" preview />
    </>
  );
}

// 화면을 다시 그리지 않고 그림만 조금 옮긴다. 터치로 스크롤할 때는 고정한다.
function followPointer(event: PointerEvent<HTMLDivElement>) {
  if (event.pointerType !== "mouse") return;
  const node = event.currentTarget;
  const bounds = node.getBoundingClientRect();
  node.style.setProperty(
    "--drift-x",
    `${((event.clientX - bounds.left) / bounds.width - 0.5) * 14}px`,
  );
  node.style.setProperty(
    "--drift-y",
    `${((event.clientY - bounds.top) / bounds.height - 0.5) * 10}px`,
  );
}

function Intermission() {
  return (
    <div
      className="showcase demo-row-height relative isolate mt-3 flex items-center overflow-hidden rounded-2xl bg-cream px-4 sm:mt-5 md:mt-7 md:px-8 lg:px-10"
      onPointerMove={followPointer}
      onPointerLeave={({ currentTarget }) => {
        currentTarget.style.removeProperty("--drift-x");
        currentTarget.style.removeProperty("--drift-y");
      }}
    >
      <div className="showcase-copy z-10">
        <p className="text-heading-20 font-black tracking-[-0.04em] sm:text-heading-24 lg:text-heading-28">
          말하듯 찾고,
          <br className="sm:hidden" />{" "}
          <span className="text-action-strong">라이브로</span> 만나요
        </p>
        <p className="mt-1 text-caption-13 font-medium break-keep text-fruit-ink max-[360px]:max-w-34 md:text-body-14">
          실시간 방송은 잠시 쉬고 있어요.
        </p>
        <div className="mt-3 flex items-center gap-2 sm:absolute sm:top-1/2 sm:right-4 sm:mt-0 sm:-translate-y-1/2 md:right-8 lg:right-10">
          <Link
            to="/categories"
            className={`group inline-flex min-h-11 items-center gap-1 whitespace-nowrap rounded-xl salgu-action bg-action px-3 text-body-14 font-bold text-white hover:bg-action-strong md:min-h-12 md:gap-3 md:px-5 md:text-body-15 ${FOCUS}`}
          >
            전체 상품 보기
            <NextIcon className="size-4 motion-safe:transition-transform motion-safe:group-hover:translate-x-1" />
          </Link>
          <Soon
            feature="R-207"
            className="text-gray-500! border-gray-500/50! bg-white/80! max-[900px]:hidden!"
          >
            지난 방송
          </Soon>
        </div>
      </div>
      <div className="showcase-art pointer-events-none" aria-hidden="true">
        <SignalRings className="showcase-signal absolute -z-10 text-white" />
        <img
          src={storefront}
          fetchPriority="high"
          width="1440"
          height="864"
          alt=""
        />
      </div>
    </div>
  );
}
