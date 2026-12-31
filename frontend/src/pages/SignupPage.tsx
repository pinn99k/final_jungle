import { type FormEvent, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router";
import { signup } from "../api/auth";
import type { ApiError } from "../api/client";
import { agreedInfo, NO_INFO } from "../api/optionalInfo";
import { FormBox } from "../auth/FormBox";
import {
  OptionalInfoConsent,
  OptionalInfoFields,
} from "../auth/OptionalInfoFields";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button, FOCUS } from "../ui/parts";

export function SignupPage() {
  // 로그인 화면이 넘긴 돌아갈 곳. 로그인 화면으로 그대로 돌려준다.
  const from: unknown = useLocation().state?.from;
  const navigate = useNavigate();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [passwordAgain, setPasswordAgain] = useState("");
  const [nickname, setNickname] = useState("");
  const [agreed, setAgreed] = useState(false);
  const [info, setInfo] = useState(NO_INFO);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<ApiError>();

  const againInput = useRef<HTMLInputElement>(null);
  // 두 칸 가운데 어느 쪽을 고쳐도 다시 견준다. 다르면 브라우저가 보내지 않는다.
  const compare = (first: string, again: string) =>
    againInput.current?.setCustomValidity(
      first === again ? "" : "비밀번호가 서로 달라요. 다시 적어 주세요.",
    );

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setSending(true);
    setError(undefined);
    signup({
      email,
      password,
      nickname,
      // 골랐다가 동의를 끈 것은 보내지 않는다.
      optionalInfo: agreed ? agreedInfo(info) : null,
    }).then(
      // 뒤로 가기로 돌아와 또 가입하지 않게 이 화면을 기록에서 바꾼다.
      () =>
        navigate("/login", { replace: true, state: { from, joined: true } }),
      (failure: ApiError) => {
        setError(failure);
        setSending(false);
      },
    );
  };

  return (
    <FormBox title="회원가입" signup>
      <form onSubmit={submit} className="grid gap-5">
        <Field label="이메일">
          <input
            type="email"
            name="email"
            autoComplete="username"
            placeholder="name@example.com"
            required
            maxLength={254}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            className={INPUT}
          />
        </Field>
        <Field label="비밀번호" hint="8자 이상 입력해 주세요.">
          <input
            type="password"
            name="password"
            autoComplete="new-password"
            required
            minLength={8}
            value={password}
            onChange={({ target }) => {
              setPassword(target.value);
              compare(target.value, passwordAgain);
            }}
            className={INPUT}
          />
        </Field>
        <Field
          label="비밀번호 확인"
          isFixed={passwordAgain !== "" && password === passwordAgain}
        >
          <input
            ref={againInput}
            type="password"
            name="passwordAgain"
            placeholder="비밀번호를 한 번 더 입력해 주세요"
            autoComplete="new-password"
            required
            value={passwordAgain}
            onChange={({ target }) => {
              setPasswordAgain(target.value);
              compare(password, target.value);
            }}
            className={INPUT}
          />
        </Field>
        <Field
          label="닉네임"
          hint="채팅에 보여요. 한글, 영문, 숫자로 30자까지 적어 주세요."
        >
          <input
            name="nickname"
            autoComplete="nickname"
            required
            maxLength={30}
            pattern=" *[가-힣A-Za-z0-9_.\-]+( [가-힣A-Za-z0-9_.\-]+)* *"
            title="완성된 한글, 영문, 숫자, _ . - 로 적고 빈칸은 한 칸씩만 넣어 주세요."
            value={nickname}
            onChange={(event) => setNickname(event.target.value)}
            className={INPUT}
          />
        </Field>
        <OptionalInfoConsent agreed={agreed} onAgree={setAgreed} />
        {agreed && <OptionalInfoFields value={info} onChange={setInfo} />}
        <Button type="submit" disabled={sending} className="min-h-14">
          {sending ? "가입하는 중" : "가입하기"}
        </Button>
        {error && <FieldError>{error.message}</FieldError>}
      </form>
      <p className="account-alt">
        이미 계정이 있으신가요?
        <Link to="/login" state={{ from }} className={FOCUS}>
          로그인하기
        </Link>
      </p>
    </FormBox>
  );
}
