import { type FormEvent, useState } from "react";
import { login } from "../api/auth";
import type { ApiError } from "../api/client";
import { Button, PageTitle } from "../ui/parts";

const INPUT =
  "mt-1 block min-h-11 w-full rounded-lg border border-neutral-300 bg-white px-3 text-base";

export function LoginPage() {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<ApiError>();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError(undefined);
    login(email, password).then(
      // 로그인하기 전에 읽은 것이 남지 않도록 화면을 처음부터 연다.
      () => location.replace("/"),
      (failure: ApiError) => {
        setError(failure);
        setSending(false);
      },
    );
  };

  return (
    <div className="mx-auto max-w-sm">
      <PageTitle>로그인</PageTitle>
      <form onSubmit={submit} className="flex flex-col gap-4">
        <label className="text-sm font-medium">
          이메일
          <input
            type="email"
            name="email"
            autoComplete="username"
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            className={INPUT}
          />
        </label>
        <label className="text-sm font-medium">
          비밀번호
          <input
            type="password"
            name="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            className={INPUT}
          />
        </label>
        {error && (
          <p role="alert" className="text-sm text-red-700">
            {error.message}
          </p>
        )}
        <Button type="submit" disabled={sending}>
          {sending ? "로그인하는 중" : "로그인"}
        </Button>
      </form>
    </div>
  );
}
