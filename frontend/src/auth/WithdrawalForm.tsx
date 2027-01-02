import { useMutation } from "@tanstack/react-query";
import { useRef, useState } from "react";
import {
  announceWithdrawal,
  isUnanswered,
  type Member,
  withdraw,
} from "../api/auth";
import { ApiError } from "../api/client";
import { leaveWithoutAsking } from "../app/leaving";
import { ConfirmButton } from "../ui/ConfirmButton";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";

/** 탈퇴. 지우는 것과 남는 것을 보이고, 비밀번호를 받은 뒤 한 번 더 묻는다. 임시 계정은 비밀번호가 없어 묻기만 한다. */
export function WithdrawalForm({
  member,
  onFailure,
}: {
  member: Member;
  onFailure: (failure: ApiError) => void;
}) {
  const isGuest = !!member.expiresAt;
  const [password, setPassword] = useState("");
  const unanswered = useRef(false);
  const leave = useMutation({
    mutationFn: async () => {
      try {
        return await withdraw(member.id, isGuest ? undefined : password);
      } catch (error) {
        const code = error instanceof ApiError ? error.code : undefined;
        // 앞서 답을 받지 못한 요청이 뒤늦게 됐으면 다시 눌렀을 때 로그인이 없다.
        if (unanswered.current && code === "UNAUTHORIZED") {
          announceWithdrawal();
          return "unknown";
        }
        if (isUnanswered(error) || code?.startsWith("WITHDRAWAL_")) {
          unanswered.current = true;
        }
        throw error;
      }
    },
    // 읽어 둔 회원 정보가 남지 않게 화면을 처음부터 연다.
    onSuccess: (result) =>
      leaveWithoutAsking(() =>
        location.replace(
          result === "done" ? "/login?withdrawn" : "/login?withdrawn=unknown",
        ),
      ),
    onError: onFailure,
  });
  // 옮겨 가는 동안에도 다시 누를 수 없게 한다.
  const isBusy = leave.isPending || leave.isSuccess;

  return (
    <form
      className="grid gap-5"
      // 비밀번호 칸에서 Enter를 눌러도 묻지 않고 보내지 않는다.
      onSubmit={(event) => event.preventDefault()}
    >
      <h2 className="text-heading-20 font-bold">탈퇴하기</h2>
      <ul className="list-disc pl-5 text-body-15 break-keep">
        <li>
          {isGuest
            ? "닉네임, 장바구니, 알림, 배송지와 주문에 적은 받는 곳을 지워요."
            : "이메일, 닉네임, 비밀번호, 장바구니, 알림, 맞춤 추천 정보, 배송지와 주문에 적은 받는 곳을 지워요."}{" "}
          되돌릴 수 없어요.
        </li>
        <li>
          주문 기록은 5년 동안 남아요. 탈퇴하면 내 주문을 다시 볼 수 없어요.
        </li>
        <li>
          작성한 상품 문의와 그 답은 지워져요. 판매자가 따로 등록한 공식 Q&A는
          남아요.
        </li>
        <li>채팅에 쓴 글은 남고, 이름은 '탈퇴한 회원'으로 보여요.</li>
      </ul>
      <fieldset disabled={isBusy} className="contents">
        {!isGuest && (
          <>
            <input
              type="email"
              name="email"
              autoComplete="username"
              value={member.email ?? ""}
              readOnly
              hidden
            />
            <Field label="탈퇴하려면 비밀번호를 적어 주세요">
              <input
                type="password"
                name="withdrawalPassword"
                autoComplete="current-password"
                value={password}
                onChange={(event) => {
                  setPassword(event.target.value);
                  leave.reset();
                }}
                className={INPUT}
              />
            </Field>
          </>
        )}
        <div>
          <ConfirmButton
            tone="plain"
            isBusy={isBusy}
            disabled={!isGuest && !password}
            busyLabel="탈퇴하는 중"
            title="정말 탈퇴할까요?"
            about="계정을 지우고 모든 기기에서 로그아웃해요. 되돌릴 수 없어요."
            cancel="그대로 두기"
            confirm="탈퇴하기"
            confirmTone="danger"
            onConfirm={() => leave.mutate()}
          >
            탈퇴하기
          </ConfirmButton>
        </div>
      </fieldset>
      {leave.error && <FieldError>{leave.error.message}</FieldError>}
    </form>
  );
}
