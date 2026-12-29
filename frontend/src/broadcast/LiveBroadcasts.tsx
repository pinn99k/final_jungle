import type { PointerEvent } from "react";
import { Link } from "react-router";
import { NextIcon } from "../ui/icons";
import { FOCUS, Notice } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { SignalRings } from "./SignalRings";
import { LiveStage } from "./LiveStage";
import { LIVE_HEIGHT } from "./liveHeight";
import { useLiveBroadcasts } from "./useLiveBroadcasts";
import storefront from "./salgu.webp";
import "./showcase.css";

export function LiveBroadcasts() {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();

  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="sr-only">
        방송 중
      </h2>
      {broadcasts?.length ? (
        <LiveStage broadcasts={broadcasts} outdated={error !== null} />
      ) : broadcasts && !error ? (
        <Intermission />
      ) : (
        <div
          className={`${LIVE_HEIGHT} flex items-center justify-center rounded-xl bg-white`}
        >
          {error ? (
            <Notice onRetry={refetch}>{error.message}</Notice>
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
      className={`relative isolate flex flex-col items-center justify-center overflow-hidden showcase rounded-2xl bg-cream px-4 text-center md:flex-row md:justify-start md:pl-10 md:text-left lg:pl-12 xl:pl-16 ${LIVE_HEIGHT}`}
      onPointerMove={followPointer}
      onPointerLeave={({ currentTarget }) => {
        currentTarget.style.removeProperty("--drift-x");
        currentTarget.style.removeProperty("--drift-y");
      }}
    >
      <div className="showcase-copy z-10">
        <p className="text-heading-28 font-black text-balance tracking-[-0.04em] md:text-display-40 xl:text-display-48">
          말하듯 찾고,
          <br />
          <span className="relative text-action-strong">
            라이브로
            <svg
              aria-hidden="true"
              className="absolute -bottom-1 left-0 h-2 w-full overflow-visible text-apricot md:-bottom-1.5"
              viewBox="0 0 160 8"
              preserveAspectRatio="none"
            >
              <path
                d="M0 7 Q42 -3 130 2 Q150 3 159 7 Q89 2 0 8Z"
                fill="currentColor"
              />
            </svg>
          </span>{" "}
          만나요
        </p>
        <p className="mt-4 text-body-14 font-medium break-keep md:mt-5 md:text-body-15">
          지금은 라이브가 잠시 쉬고 있어요.
        </p>
        <div className="mt-5 flex items-center justify-center gap-2 min-[360px]:gap-3 md:mt-7 md:justify-start">
          <Link
            to="/categories"
            className={`group inline-flex min-h-12 items-center justify-center gap-2 whitespace-nowrap rounded-xl salgu-action bg-action px-3 min-[360px]:px-5 min-[360px]:gap-3 text-body-15 font-bold text-white hover:bg-action-strong motion-safe:transition-colors ${FOCUS}`}
          >
            전체 상품 보기
            <NextIcon className="size-4 motion-safe:transition-transform motion-safe:group-hover:translate-x-1" />
          </Link>
          <Soon
            feature="R-207"
            className="text-gray-500! border-gray-500/50! bg-white/45! max-[360px]:px-2!"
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
