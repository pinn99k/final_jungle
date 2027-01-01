import { useRef, useState } from "react";
import { Field } from "../ui/Field";
import { INPUT } from "../ui/input";

/** 채팅에 보일 이름. 가입할 때와 바꿀 때 함께 쓴다. */
export function NicknameField({
  value,
  onChange,
}: {
  value: string;
  onChange: (nickname: string) => void;
}) {
  return (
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
        value={value}
        onChange={(event) => onChange(event.target.value)}
        className={INPUT}
      />
    </Field>
  );
}

/** 새로 정하는 비밀번호와 확인. 두 칸이 다르면 브라우저가 폼을 보내지 않는다. */
export function NewPasswordFields({
  label,
  value,
  onChange,
}: {
  /** '비밀번호'나 '새 비밀번호'. */
  label: string;
  value: string;
  onChange: (password: string) => void;
}) {
  const [again, setAgain] = useState("");
  const againInput = useRef<HTMLInputElement>(null);
  // 두 칸 가운데 어느 쪽을 고쳐도 다시 견준다.
  const compare = (first: string, second: string) =>
    againInput.current?.setCustomValidity(
      first === second ? "" : "비밀번호가 서로 달라요. 다시 적어 주세요.",
    );

  return (
    <>
      <Field label={label} hint="8자 이상 입력해 주세요.">
        <input
          type="password"
          name="password"
          autoComplete="new-password"
          required
          minLength={8}
          value={value}
          onChange={({ target }) => {
            onChange(target.value);
            compare(target.value, again);
          }}
          className={INPUT}
        />
      </Field>
      <Field label={`${label} 확인`} isFixed={again !== "" && value === again}>
        <input
          ref={againInput}
          type="password"
          name="passwordAgain"
          placeholder="비밀번호를 한 번 더 입력해 주세요"
          autoComplete="new-password"
          required
          value={again}
          onChange={({ target }) => {
            setAgain(target.value);
            compare(value, target.value);
          }}
          className={INPUT}
        />
      </Field>
    </>
  );
}
