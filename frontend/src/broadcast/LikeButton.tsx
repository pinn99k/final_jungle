import { ChangeSignal } from "../ui/ChangeSignal";
import { useState } from "react";
import { Link } from "react-router";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import type { Live } from "../live/useLive";
import { comma } from "../ui/format";
import { HeartFilledIcon, HeartIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { useLikes } from "./useLikes";

type Props = {
  broadcastId: number;
  /** 누를 수 있는 때인가. 끝난 방송은 수만 보여 준다. */
  open: boolean;
  live: Live;
};

// 누른 버튼이 링크로 바뀌어도 키보드로 바로 이어 갈 수 있게 한다.
function focusLogin(link: HTMLAnchorElement | null) {
  link?.focus({ preventScroll: true });
}

/** 방송 제목 옆의 좋아요. 누르는 일은 useLikes가 맡는다. */
export function LikeButton({ broadcastId, open, live }: Props) {
  const member = useMember();
  const fromHere = useFromHere();
  const { likes, error, reload, failure, toggle } = useLikes(broadcastId, live);
  const [askedLogin, setAskedLogin] = useState(false);

  if (error) {
    return (
      <Button tone="plain" className="max-lg:px-3!" onClick={() => reload()}>
        좋아요 다시 불러오기
      </Button>
    );
  }
  if (!open) {
    return (
      <p className="flex items-center gap-1.5 text-body-14 font-semibold text-gray-500 tabular-nums">
        <HeartIcon className="size-5" />
        <span className="max-lg:sr-only">좋아요</span>
        {likes && (
          <ChangeSignal value={likes.count}>{comma(likes.count)}</ChangeSignal>
        )}
      </p>
    );
  }
  const needsLogin = askedLogin || failure?.code === "UNAUTHORIZED";
  if (needsLogin) {
    return (
      <Link
        ref={focusLogin}
        to="/login"
        state={fromHere}
        className={`inline-flex min-h-11 items-center gap-1.5 rounded-full border border-brand-400 px-3 text-body-14 font-bold text-brand-600 hover:bg-brand-50 motion-safe:transition-colors ${FOCUS}`}
      >
        <HeartIcon className="size-5 text-signal" />
        <span className="lg:hidden">
          <span className="sr-only">좋아요를 누르려면 </span>로그인하기
        </span>
        <span className="max-lg:hidden">로그인하고 좋아요 누르기</span>
      </Link>
    );
  }
  return (
    <>
      <Button
        tone="plain"
        aria-pressed={likes?.mine ?? false}
        disabled={!likes || member === undefined}
        onClick={() => (member ? toggle() : setAskedLogin(true))}
        className="gap-2 rounded-full! tabular-nums max-lg:px-3! [&>svg]:text-signal aria-pressed:border-signal aria-pressed:font-bold enabled:hover:border-signal"
      >
        {likes?.mine ? <HeartFilledIcon /> : <HeartIcon />}
        {/* 휴대폰에서는 방송 제목이 잘리지 않게 하트와 수만 보인다. */}
        <span className="max-lg:sr-only">좋아요</span>
        {likes && (
          <ChangeSignal value={likes.count}>{comma(likes.count)}</ChangeSignal>
        )}
      </Button>
      {failure && (
        <p role="alert" className="w-full text-right text-body-14 text-danger">
          반영되지 않았어요. 다시 눌러 주세요.
        </p>
      )}
    </>
  );
}
