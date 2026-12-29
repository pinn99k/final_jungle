import { useState } from "react";
import { LivePlayer } from "../broadcast/LivePlayer";
import { Button, LinkButton } from "../ui/parts";
import { Stage } from "./Stage";

type Props = {
  title: string;
  live: boolean;
  playbackUrl?: string | null;
  product?: string;
};

/** 맡긴 기업은 송출을 건드리지 않고 진행자가 보내는 영상만 본다. */
export function CompanyStage({ title, live, playbackUrl, product }: Props) {
  const [play, setPlay] = useState(false);
  const [muted, setMuted] = useState(true);
  return (
    <Stage
      monitoring
      title={title}
      status={
        live ? "방송 중 · 기업용 진행 화면" : "시작 전 · 기업용 진행 화면"
      }
      power={<LinkButton to="/studio">내 방송으로</LinkButton>}
      controls={
        <div className="flex h-full flex-col justify-center">
          <p className="text-body-14 text-brand-400">지금 소개 중</p>
          <p
            role="status"
            className="line-clamp-2 text-heading-28 font-bold break-keep wrap-anywhere"
          >
            {live ? (product ?? "없음") : "방송 시작 전이에요"}
          </p>
        </div>
      }
    >
      <div className="flex size-full items-center justify-center">
        {!live || !playbackUrl ? (
          <p
            role="status"
            className="px-4 text-center narrow:absolute narrow:top-3"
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
            className="narrow:absolute narrow:top-2 narrow:z-20"
            onClick={() => setPlay(true)}
          >
            방송 영상 보기
          </Button>
        )}
      </div>
    </Stage>
  );
}
