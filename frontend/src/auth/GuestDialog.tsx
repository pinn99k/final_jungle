import { useMutation } from "@tanstack/react-query";
import { useEffect, useId, useRef, useState } from "react";
import { Link } from "react-router";
import { startGuest, TERMS_VERSION } from "../api/auth";
import type { ApiError } from "../api/client";
import { leaveWithoutAsking } from "../app/leaving";
import { FieldError } from "../ui/Field";
import { Button, FOCUS } from "../ui/parts";
import { AgreementFields } from "./AgreementFields";
import { useFromHere } from "./useFromHere";

const LINK = `inline-flex min-h-11 items-center font-bold underline underline-offset-4 ${FOCUS}`;

/**
 * 가입 없이 써 보는 임시 계정을 시작하는 창(#485). 열려 있는 동안만 그린다. 약관과 나이는 가입 화면처럼 직접 체크한다.
 *
 * <p>구매 창 안에 그리므로 여기서 생긴 닫기와 누르기가 바깥의 창으로 올라가지 않게 막는다.
 */
export function GuestDialog({ onClose }: { onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const fromHere = useFromHere();
  const [terms, setTerms] = useState(false);
  const [over14, setOver14] = useState(false);
  /** 다시 그리기 전에 한 번 더 누른 것도 막는다. 계정이 둘 생긴다. */
  const sent = useRef(false);
  const start = useMutation<void, ApiError>({
    mutationFn: () =>
      startGuest({ termsVersion: terms ? TERMS_VERSION : "", over14 }),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    // 웹소켓과 회원 정보를 새로 잇도록 처음부터 연다.
    onSuccess: () => leaveWithoutAsking(() => location.reload()),
    onError: () => {
      sent.current = false;
    },
  });
  // 새로 여는 동안에도 다시 누를 수 없게 한다.
  const isBusy = start.isPending || start.isSuccess;
  /** 보내는 동안 다른 화면으로 가면 답을 못 보고, 계정이 생긴 채 로그인이나 가입을 하게 된다. */
  const stay = (event: { preventDefault: () => void }) => {
    if (sent.current) event.preventDefault();
  };

  useEffect(() => {
    const box = dialog.current;
    box?.showModal();
    // 닫고 나서 사라져야 초점이 누른 버튼으로 돌아간다.
    return () => box?.close();
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.stopPropagation();
        if (isBusy) event.preventDefault();
      }}
      onClose={(event) => {
        event.stopPropagation();
        if (event.currentTarget.open) return;
        // 브라우저는 Esc를 거듭 누르면 막아도 닫는다.
        if (isBusy) event.currentTarget.showModal();
        else onClose();
      }}
      onClick={(event) => {
        event.stopPropagation();
        if (event.target === event.currentTarget && !isBusy) onClose();
      }}
      className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-left font-normal text-gray-900 shadow-float backdrop:bg-black/45 text-shadow-none"
    >
      <form
        className="grid gap-4 p-6"
        onSubmit={(event) => {
          event.preventDefault();
          if (sent.current) return;
          sent.current = true;
          start.mutate();
        }}
      >
        <h2 id={titleId} className="text-heading-20 font-bold">
          가입 없이 시작하기
        </h2>
        <p className="text-body-14 break-keep">
          닉네임은 자동으로 정해져요. 24시간 뒤에 계정이 사라져요. 로그아웃하면
          다시 들어올 수 없어요.
        </p>
        <fieldset disabled={isBusy} className="contents">
          <AgreementFields
            terms={terms}
            onTerms={(agreed) => {
              setTerms(agreed);
              start.reset();
            }}
            over14={over14}
            onOver14={(checked) => {
              setOver14(checked);
              start.reset();
            }}
            collected="닉네임과 동의 기록을"
          />
        </fieldset>
        {start.error && <FieldError>{start.error.message}</FieldError>}
        <div className="flex gap-2">
          <Button
            tone="plain"
            disabled={isBusy}
            onClick={onClose}
            className="min-h-12 grow"
          >
            닫기
          </Button>
          <Button type="submit" disabled={isBusy} className="min-h-12 grow-2">
            {isBusy ? "시작하는 중" : "시작하기"}
          </Button>
        </div>
        <p className="flex flex-wrap justify-center gap-x-5 text-body-14">
          <Link
            to="/login"
            state={fromHere}
            onClick={stay}
            aria-disabled={isBusy || undefined}
            className={LINK}
          >
            로그인
          </Link>
          <Link
            to="/signup"
            state={fromHere}
            onClick={stay}
            aria-disabled={isBusy || undefined}
            className={LINK}
          >
            이메일로 가입하기
          </Link>
        </p>
      </form>
    </dialog>
  );
}
