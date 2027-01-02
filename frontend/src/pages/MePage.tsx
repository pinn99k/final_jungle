import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { AddressBook } from "../address/AddressBook";
import type { Member } from "../api/auth";
import type { ApiError } from "../api/client";
import {
  agreeOptionalInfo,
  editOptionalInfo,
  NO_INFO,
  type SavedOptionalInfo,
  withdrawOptionalInfo,
} from "../api/optionalInfo";
import { OPTIONAL_INFO_KEY, optionalInfoQuery } from "../api/queries";
import { isLeaving } from "../app/leaving";
import { NicknameForm, PasswordForm } from "../auth/AccountForms";
import { BuyerOnly } from "../auth/BuyerOnly";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import {
  OptionalInfoConsent,
  OptionalInfoFields,
  OptionalInfoTerms,
} from "../auth/OptionalInfoFields";
import { watchSessionChange } from "../auth/sessionSync";
import { WithdrawalForm } from "../auth/WithdrawalForm";
import { ConfirmButton } from "../ui/ConfirmButton";
import { FieldError } from "../ui/Field";
import { koreanDay, koreanTime, toKoreanInput } from "../ui/format";
import { Button, Notice, PageTitle } from "../ui/parts";

export function MePage() {
  const member = useMember();
  return (
    <div className="mx-auto max-w-2xl">
      <PageTitle>내 정보</PageTitle>
      <BuyerOnly>{member && <MyInfo member={member} />}</BuyerOnly>
    </div>
  );
}

function MyInfo({ member }: { member: Member }) {
  const queries = useQueryClient();
  const [lost, setLost] = useState<string>();
  // 임시 계정(#485)에는 비밀번호가 없고 맞춤 추천 정보를 묻지 않는다.
  const isGuest = !!member.expiresAt;
  const { data, error, refetch } = useQuery({
    ...optionalInfoQuery(member.id),
    enabled: !lost && !isGuest,
  });

  // 다른 탭에서 계정이 바뀌면 앞사람의 정보를 숨긴다.
  useEffect(
    () =>
      watchSessionChange(() => {
        // 이 탭에서 탈퇴해 옮겨 가는 중이다.
        if (isLeaving()) return;
        setLost("FORBIDDEN");
        void queries.cancelQueries({ queryKey: OPTIONAL_INFO_KEY });
        queries.removeQueries({ queryKey: OPTIONAL_INFO_KEY });
      }),
    [queries],
  );

  const why = lost ?? error?.code;
  if (why === "UNAUTHORIZED") {
    return <Notice action={<LoginLink />}>다시 로그인해 주세요.</Notice>;
  }
  if (why === "FORBIDDEN") {
    return (
      <Notice
        action={<Button onClick={() => location.reload()}>새로 고치기</Button>}
      >
        로그인한 계정이 바뀌었어요.
      </Notice>
    );
  }
  const onFailure = ({ code }: ApiError) => {
    if (code === "UNAUTHORIZED" || code === "FORBIDDEN") setLost(code);
  };
  return (
    <div className="grid gap-14">
      {member.expiresAt && (
        <p className="rounded-xl bg-gray-50 p-4 text-body-15 font-bold break-keep">
          임시 계정은 {koreanTime(member.expiresAt)}에 사라져요.
        </p>
      )}
      <NicknameForm member={member} onFailure={onFailure} />
      {!isGuest && <PasswordForm member={member} onFailure={onFailure} />}
      <AddressBook memberId={member.id} onFailure={onFailure} />
      {isGuest ? null : data === undefined ? (
        error ? (
          <Notice onRetry={refetch}>{error.message}</Notice>
        ) : (
          <Notice>불러오는 중</Notice>
        )
      ) : (
        <OptionalInfoForm
          memberId={member.id}
          saved={data}
          onFailure={onFailure}
        />
      )}
      <WithdrawalForm member={member} onFailure={onFailure} />
    </div>
  );
}

/** 맞춤 추천에 쓰려고 동의를 받은 정보. 보고, 바꾸고, 동의를 철회한다. */
function OptionalInfoForm({
  memberId,
  saved,
  onFailure,
}: {
  memberId: number;
  /** 동의하지 않았으면 null. */
  saved: SavedOptionalInfo | null;
  onFailure: (failure: ApiError) => void;
}) {
  const queries = useQueryClient();
  const [info, setInfo] = useState(saved ?? NO_INFO);
  const [agreed, setAgreed] = useState(false);
  const [done, setDone] = useState("");

  /**
   * 지금 저장된 것을 읽어 칸에 보인다. 동의한 때만 새로 읽고 칸에 옛 값을 두면, 그사이 다른 탭에서 다시 동의하고 적은 것을 다음 저장이
   * 덮는다. 그래서 칸은 언제나 함께 바꾸고, 보내는 동안에는 고치지 못하게 잠근다.
   */
  const showSaved = async () => {
    try {
      const now = await queries.fetchQuery(optionalInfoQuery(memberId));
      setInfo(now ?? NO_INFO);
      setAgreed(false);
    } catch (failure) {
      onFailure(failure as ApiError);
    }
  };

  const save = useMutation({
    mutationFn: () =>
      saved
        ? editOptionalInfo(memberId, saved.consentedAt, info)
        : agreeOptionalInfo(memberId, info),
    onMutate: () => setDone(""),
    onSuccess: async () => {
      await showSaved();
      setDone("저장했어요.");
    },
    onError: async (failure: ApiError) => {
      onFailure(failure);
      // 다른 탭에서 철회했거나 먼저 동의했다. 지운 것이 화면에 남지 않게 지금 저장된 것으로 바꾼다.
      if (failure.code === "INVALID_STATE") await showSaved();
    },
  });
  const withdraw = useMutation({
    mutationFn: () => withdrawOptionalInfo(memberId),
    onMutate: () => setDone(""),
    onSuccess: () => {
      queries.setQueryData(optionalInfoQuery(memberId).queryKey, null);
      setInfo(NO_INFO);
      setAgreed(false);
      setDone("동의를 철회하고 모두 지웠어요.");
    },
    onError: onFailure,
  });
  const isBusy = save.isPending || withdraw.isPending;
  const failure = save.error ?? withdraw.error;

  return (
    <form
      className="grid gap-5"
      onSubmit={(event) => {
        event.preventDefault();
        withdraw.reset();
        save.mutate();
      }}
    >
      <h2 className="text-heading-20 font-bold">맞춤 추천 정보</h2>
      <fieldset disabled={isBusy} className="contents">
        {saved ? (
          <div>
            <p className="mb-2 text-body-15 font-bold">
              {koreanDay(
                toKoreanInput(new Date(saved.consentedAt)).slice(0, 10),
              )}
              에 동의했어요
            </p>
            <OptionalInfoTerms />
          </div>
        ) : (
          <OptionalInfoConsent agreed={agreed} onAgree={setAgreed} />
        )}
        {(saved || agreed) && (
          <>
            <OptionalInfoFields
              value={info}
              onChange={(next) => {
                setInfo(next);
                setDone("");
              }}
            />
            <div className="flex flex-wrap gap-3">
              <Button
                type="submit"
                tone="plain"
                disabled={isBusy}
                className="min-h-14"
              >
                {save.isPending ? "저장하는 중" : "저장하기"}
              </Button>
              {saved && (
                <ConfirmButton
                  tone="plain"
                  isBusy={isBusy}
                  busyLabel={
                    withdraw.isPending ? "지우는 중" : "동의 철회하고 지우기"
                  }
                  title="동의를 철회할까요?"
                  about="저장한 관심사, 출생연도, 성별을 모두 지워요. 되돌릴 수 없지만 다시 동의하고 적을 수 있어요."
                  cancel="그대로 두기"
                  confirm="철회하고 지우기"
                  confirmTone="danger"
                  onConfirm={() => {
                    save.reset();
                    withdraw.mutate();
                  }}
                >
                  동의 철회하고 지우기
                </ConfirmButton>
              )}
            </div>
          </>
        )}
      </fieldset>
      <p role="status" className="text-body-15 font-medium empty:hidden">
        {done}
      </p>
      {failure && <FieldError>{failure.message}</FieldError>}
    </form>
  );
}
