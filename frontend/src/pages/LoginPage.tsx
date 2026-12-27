import { type FormEvent, useState } from "react";
import { useLocation } from "react-router";
import { login } from "../api/auth";
import type { ApiError } from "../api/client";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, PageTitle } from "../ui/parts";
import { Soon } from "../ui/Soon";

export function LoginPage() {
  const from: unknown = useLocation().state?.from;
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
    <div className="mx-auto max-w-110 pt-4 md:mt-8 md:rounded-xl md:border md:border-gray-200 md:p-8">
      <PageTitle>로그인</PageTitle>
      <form onSubmit={submit} className="grid gap-5">
        <Field label="이메일">
          <input
            type="email"
            name="email"
            autoComplete="username"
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
      <div className="mt-6 grid gap-2 border-t border-gray-200 pt-6">
        <Soon feature="R-013" className="min-h-12">
          카카오로 로그인
        </Soon>
        <Soon feature="R-007" className="min-h-12">
          이메일로 가입하기
        </Soon>
      </div>
    </div>
  );
}
