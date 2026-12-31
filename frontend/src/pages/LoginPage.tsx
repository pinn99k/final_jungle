import { type FormEvent, useState } from "react";
import { Link, useLocation } from "react-router";
import { login } from "../api/auth";
import type { ApiError } from "../api/client";
import { FormBox } from "../auth/FormBox";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";

export function LoginPage() {
  const { state, search } = useLocation();
  // 탈퇴는 화면을 처음부터 열어 옮겨 오므로 주소로 받는다.
  const left = new URLSearchParams(search).get("withdrawn");
  const from: unknown = state?.from;
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<ApiError>();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError(undefined);
    login(email, password).then(
      // 로그인하기 전에 읽은 것이 남지 않도록 보던 화면을 처음부터 연다.
      // 우리 주소를 앞에 붙인다. 보던 주소가 `//다른곳`이면 브라우저가 다른 사이트로 읽는다.
      // '/'로 시작하지 않으면 우리 주소에 이어 붙어 다른 사이트 이름이 될 수 있어 버린다.
      () =>
        location.replace(
          location.origin +
            (typeof from === "string" && from.startsWith("/") ? from : "/"),
        ),
      (failure: ApiError) => {
        setError(failure);
        setSending(false);
      },
    );
  };

  return (
    <FormBox title="로그인">
      {state?.joined && (
        <p role="status" className="mb-5 text-body-14">
          가입했어요. 적은 이메일과 비밀번호로 로그인해 주세요.
        </p>
      )}
      {left !== null && (
        <p role="status" className="mb-5 text-body-14 break-keep">
          {left === "unknown"
            ? "로그인이 풀렸지만 탈퇴가 됐다는 답은 받지 못했어요. 됐을 수 있어요. 같은 이메일과 비밀번호로 로그인되지 않으면 탈퇴된 거예요."
            : "탈퇴했어요. 로그인도 풀렸어요."}
        </p>
      )}
      <form onSubmit={submit} className="grid gap-5">
        <Field label="이메일">
          <input
            type="email"
            name="email"
            autoComplete="username"
            placeholder="name@example.com"
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            className={INPUT}
          />
        </Field>
        <Field label="비밀번호">
          <input
            type="password"
            name="password"
            autoComplete="current-password"
            placeholder="비밀번호를 입력해 주세요"
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            className={INPUT}
          />
        </Field>
        <Button type="submit" disabled={sending} className="min-h-14">
          {sending ? "로그인하는 중" : "로그인"}
        </Button>
        {error && <FieldError>{error.message}</FieldError>}
      </form>
      <Soon feature="R-013" className="mt-3 w-full min-h-12">
        카카오로 로그인 <small aria-hidden>준비 중</small>
      </Soon>
      <p className="account-alt">
        살구가 처음이신가요?
        <Link to="/signup" state={{ from }} className={FOCUS}>
          이메일로 가입하기
        </Link>
      </p>
    </FormBox>
  );
}
