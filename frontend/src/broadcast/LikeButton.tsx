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

/** 방송 제목 옆의 좋아요. 누르는 일은 useLikes가 맡는다. */
export function LikeButton({ broadcastId, open, live }: Props) {
  const member = useMember();
  const fromHere = useFromHere();
  const { likes, error, reload, failure, toggle } = useLikes(broadcastId, live);
  const [askedLogin, setAskedLogin] = useState(false);

  if (error) {
    return (
      <Button tone="plain" onClick={() => reload()}>
        좋아요 다시 불러오기
      </Button>
    );
  }
  if (!open) {
    return (
      <p className="text-body-14 text-gray-500 tabular-nums">
        좋아요 {likes && comma(likes.count)}
      </p>
    );
  }
  const needsLogin = askedLogin || failure?.code === "UNAUTHORIZED";
  return (
    <>
      <Button
        tone="plain"
        aria-pressed={likes?.mine ?? false}
        disabled={!likes || member === undefined}
        onClick={() => (member ? toggle() : setAskedLogin(true))}
        className="relative gap-2 rounded-full! tabular-nums max-sm:px-3 [&>svg]:text-signal aria-pressed:border-signal aria-pressed:bg-blush aria-pressed:font-bold aria-pressed:text-berry"
      >
        {likes?.mine ? <HeartFilledIcon /> : <HeartIcon />}
        {/* 휴대폰에서는 방송 제목이 잘리지 않게 하트와 수만 보인다. */}
        <span className="max-sm:sr-only">좋아요</span>
        {likes && comma(likes.count)}
      </Button>
      {(needsLogin || failure) && (
        <p role="alert" className="w-full text-right text-body-14">
          {needsLogin ? (
            <>
              좋아요를 누르려면{" "}
              <Link
                to="/login"
                state={fromHere}
                className={`-my-3 inline-flex min-h-11 items-center font-bold text-brand-600 underline underline-offset-4 ${FOCUS}`}
              >
                로그인
              </Link>
              해 주세요.
            </>
          ) : (
            <span className="text-danger">
              반영되지 않았어요. 다시 눌러 주세요.
            </span>
          )}
        </p>
      )}
    </>
  );
}
