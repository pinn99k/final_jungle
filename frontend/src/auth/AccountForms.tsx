import { useMutation } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { changeNickname, changePassword, type Member } from "../api/auth";
import type { ApiError } from "../api/client";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { NewPasswordFields, NicknameField } from "./AccountFields";
import { useRename } from "./member";

type Props = {
  member: Member;
  /** 로그인이 풀렸거나 계정이 바뀐 것은 화면 전체가 알아야 한다. */
  onFailure: (failure: ApiError) => void;
};

export function NicknameForm({ member, onFailure }: Props) {
  const rename = useRename();
  // 아직 고치지 않았으면 비워 둔다. 다른 탭에서 바꾼 이름이 이 칸에도 보인다.
  const [written, setWritten] = useState<string>();
  const nickname = written ?? member.nickname;
  const change = useMutation({
    // 앞뒤 빈칸은 서버가 빼고 저장한다. 화면에도 저장된 대로 보인다.
    mutationFn: () => changeNickname(member.id, nickname.trim()),
    onSuccess: () => {
      rename(nickname.trim());
      setWritten(undefined);
    },
    onError: onFailure,
  });
  return (
    <AccountForm
      title="닉네임"
      isBusy={change.isPending}
      onSubmit={() => change.mutate()}
      done={change.isSuccess && "닉네임을 바꿨어요. 전에 쓴 채팅에도 보여요."}
      failure={change.error}
    >
      <NicknameField
        value={nickname}
        onChange={(written) => {
          setWritten(written);
          change.reset();
        }}
      />
      <Button
        type="submit"
        tone="plain"
        disabled={nickname.trim() === member.nickname}
        className="min-h-14 justify-self-start"
      >
        {change.isPending ? "바꾸는 중" : "닉네임 바꾸기"}
      </Button>
    </AccountForm>
  );
}

export function PasswordForm({ member, onFailure }: Props) {
  const [currentPassword, setCurrent] = useState("");
  const [newPassword, setNew] = useState("");
  // 바꾼 뒤에 칸을 새로 만든다. 값만 지우면 꼭 적어야 하는 칸이 비었다고 빨갛게 된다.
  const [round, setRound] = useState(0);
  const change = useMutation({
    mutationFn: () =>
      changePassword(member.id, { currentPassword, newPassword }),
    onSuccess: () => {
      setCurrent("");
      setNew("");
      setRound((before) => before + 1);
    },
    onError: onFailure,
  });
  return (
    <AccountForm
      title="비밀번호"
      isBusy={change.isPending}
      onSubmit={() => change.mutate()}
      done={
        change.isSuccess &&
        "비밀번호를 바꿨어요. 다른 기기에서는 다시 로그인해야 해요."
      }
      failure={change.error}
    >
      <div key={round} className="grid gap-5">
        {/* 비밀번호 관리 프로그램이 어느 계정의 것인지 알게 한다. */}
        <input
          type="email"
          name="email"
          autoComplete="username"
          value={member.email ?? ""}
          readOnly
          hidden
        />
        <Field label="지금 비밀번호">
          <input
            type="password"
            name="currentPassword"
            autoComplete="current-password"
            required
            value={currentPassword}
            onChange={(event) => {
              setCurrent(event.target.value);
              change.reset();
            }}
            className={INPUT}
          />
        </Field>
        <NewPasswordFields
          label="새 비밀번호"
          value={newPassword}
          onChange={(written) => {
            setNew(written);
            change.reset();
          }}
        />
      </div>
      <Button
        type="submit"
        tone="plain"
        className="min-h-14 justify-self-start"
      >
        {change.isPending ? "바꾸는 중" : "비밀번호 바꾸기"}
      </Button>
    </AccountForm>
  );
}

function AccountForm({
  title,
  isBusy,
  onSubmit,
  done,
  failure,
  children,
}: {
  title: string;
  isBusy: boolean;
  onSubmit: () => void;
  done: string | false;
  failure: ApiError | null;
  children: ReactNode;
}) {
  return (
    <form
      className="grid gap-5"
      onSubmit={(event) => {
        event.preventDefault();
        onSubmit();
      }}
    >
      <h2 className="text-heading-20 font-bold">{title}</h2>
      {/* 보내는 동안 고친 것은 저장되지 않는데 저장된 것처럼 보일 수 있어, 답이 올 때까지 칸을 잠근다. */}
      <fieldset disabled={isBusy} className="contents">
        {children}
      </fieldset>
      <p role="status" className="text-body-15 font-medium empty:hidden">
        {done}
      </p>
      {failure && <FieldError>{failure.message}</FieldError>}
    </form>
  );
}
