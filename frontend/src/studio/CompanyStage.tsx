import { useState } from "react";
import type { BroadcastProduct } from "../api/broadcasts";
import { LivePlayer } from "../broadcast/LivePlayer";
import { StatusBadge } from "../ui/Badges";
import { PlayIcon, StudioIcon } from "../ui/icons";
import { Button, LinkButton } from "../ui/parts";
import { CurrentItem } from "./NextProduct";
import { Stage } from "./Stage";
import { StageTools, type StageScreen } from "./StageTools";

type Props = {
  screen: StageScreen;
  id: number;
  title: string;
  live: boolean;
  playbackUrl?: string | null;
  product?: BroadcastProduct;
  disconnected: boolean;
};

/** 맡긴 기업은 송출을 건드리지 않고 진행자가 보내는 영상만 본다. */
export function CompanyStage({
  screen,
  id,
  title,
  live,
  playbackUrl,
  product,
  disconnected,
}: Props) {
  const [play, setPlay] = useState(false);
  const [muted, setMuted] = useState(true);
  return (
    <Stage
      monitoring
      tools={<StageTools id={id} screen={screen} live={live} />}
      title={title}
      status="쇼호스트에게 맡긴 방송"
      power={
        <LinkButton to="/studio" className="shrink-0 px-3! lg:min-w-30">
          내 방송으로
        </LinkButton>
      }
      disconnected={disconnected}
      controls={
        <CurrentItem
          product={live ? product : undefined}
          empty={live ? "소개 중인 상품이 없어요" : "방송 시작 전이에요"}
        />
      }
    >
      <div className="monitor-preview flex size-full flex-col items-center justify-center gap-3">
        <span
          className={`absolute top-2 z-10 lg:top-4 ${play ? "right-2 lg:right-4" : "left-2 lg:left-4"}`}
        >
          <StatusBadge status={live ? "LIVE" : "SCHEDULED"} />
        </span>
        {(!live || !playbackUrl || !play) &&
          (live && product && !playbackUrl ? (
            <div className="monitor-photo narrow:hidden">
              <img src={product.imageUrl} alt="" />
            </div>
          ) : (
            <StudioIcon
              className={`size-10 lg:size-12 ${live ? "narrow:hidden" : ""}`}
            />
          ))}
        {!live || !playbackUrl ? (
          <p
            role="status"
            className={`px-4 text-center text-body-15 font-bold break-keep lg:text-heading-20 ${live ? "narrow:absolute narrow:top-3 narrow:pl-20" : ""}`}
          >
            {!live
              ? "진행자가 방송을 켜면 볼 수 있어요."
              : playbackUrl === undefined
                ? "영상을 확인하는 중"
                : "송출 중인 영상이 없어요."}
          </p>
        ) : play ? (
          <div className="w-full max-w-[calc(var(--camera)*16/9)]">
            {/* 업무 중인 기업을 시청자로 세지 않도록 방송 번호를 넘기지 않는다. */}
            <LivePlayer
              url={playbackUrl}
              muted={muted}
              onMute={setMuted}
              overChat
            />
          </div>
        ) : (
          <Button
            tone="overlay"
            className="shrink-0 gap-2 narrow:absolute narrow:top-2 narrow:z-20"
            onClick={() => setPlay(true)}
          >
            <PlayIcon className="size-5" />
            방송 영상 보기
          </Button>
        )}
      </div>
    </Stage>
  );
}
