import {
  cloneElement,
  type ReactElement,
  type ReactNode,
  type SyntheticEvent,
  useId,
  useState,
} from "react";
import { comma, fromKoreanInput, koreanDay, koreanTime } from "./format";

type Control = HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement;

type FieldProps = {
  label: string;
  /** 비워도 되는 칸. */
  optional?: boolean;
  /** 이름 아래에 적는 짧은 도움말. */
  hint?: string;
  /** 비밀번호 확인처럼 다른 칸을 고쳐서 맞게 됐을 때. 이 칸에는 아무 일도 일어나지 않아 알린 것이 남는다. */
  isFixed?: boolean;
  /** INPUT 모양의 칸 하나. */
  children: ReactElement<{
    id?: string;
    "aria-invalid"?: boolean;
    "aria-describedby"?: string;
  }>;
};

/**
 * 이름이 늘 위에 보이는 입력 칸. 틀린 채로 칸을 벗어나거나 보내면 칸 아래에 고치는 방법을 적는다. 무엇이 틀린
 * 것인지는 칸의 `required`, `min`, `type`이 정한다.
 */
export function Field({
  label,
  optional,
  hint,
  isFixed,
  children,
}: FieldProps) {
  const id = useId();
  const [found, setProblem] = useState("");
  const problem = isFixed ? "" : found;
  const check = ({ target }: SyntheticEvent) =>
    setProblem(howToFix(target as Control));

  return (
    <div
      className="form-field min-w-0"
      onBlur={(event) => {
        // 아직 손대지 않은 빈 칸을 지나가기만 한 것은 틀린 것이 아니다.
        if (event.target.matches(":user-invalid")) check(event);
      }}
      onInvalidCapture={check}
      // 적는 도중에는 새로 알리지 않고, 이미 알린 것만 고치는 대로 맞춘다.
      onChange={(event) => problem && check(event)}
    >
      <label htmlFor={id} className="text-body-15 font-bold">
        {label}
        {optional && <span className="font-normal text-gray-500"> (선택)</span>}
      </label>
      {hint && (
        <p
          id={`${id}-hint`}
          className="mt-1 text-caption-13 break-keep text-gray-500"
        >
          {hint}
        </p>
      )}
      {cloneElement(children, {
        id,
        "aria-invalid": problem !== "",
        "aria-describedby":
          [hint && `${id}-hint`, problem && `${id}-problem`]
            .filter(Boolean)
            .join(" ") || undefined,
      })}
      {problem && (
        <p id={`${id}-problem`} className="mt-1 text-body-14 text-danger">
          {problem}
        </p>
      )}
    </div>
  );
}

/** 맞게 적었으면 빈 글자. */
function howToFix(control: Control) {
  const { validity, validationMessage } = control;
  if (validity.valid) return "";
  if (validity.badInput) return "숫자로 적어 주세요.";
  if (validity.valueMissing) {
    return control.matches(
      "select, [type=file], [type=date], [type=datetime-local]",
    )
      ? "골라 주세요."
      : "꼭 적어 주세요.";
  }
  if (validity.typeMismatch) {
    return "이메일 주소를 다시 확인해 주세요. 예: name@example.com";
  }
  if (control instanceof HTMLInputElement) {
    // 어떤 모양이어야 하는지는 칸마다 달라 칸의 title에 적는다.
    if (validity.patternMismatch) return control.title;
    if (validity.tooShort) {
      return `${control.minLength}자 이상 적어 주세요.`;
    }
    const { min, max } = control;
    if (validity.rangeUnderflow) {
      return control.type === "number"
        ? `${comma(Number(min))}부터 적을 수 있어요.`
        : `${dayText(min)}부터 고를 수 있어요.`;
    }
    if (validity.rangeOverflow) {
      return control.type === "number"
        ? `${comma(Number(max))}까지 적을 수 있어요.`
        : `${dayText(max)}까지 고를 수 있어요.`;
    }
    if (validity.stepMismatch) return "소수점 없이 적어 주세요.";
  }
  return validationMessage;
}

/** 날짜 칸의 한계. 시각까지 고르는 칸이면 시각도 적는다. */
const dayText = (limit: string) =>
  limit.includes("T") ? koreanTime(fromKoreanInput(limit)) : koreanDay(limit);

/** 보내지 못했거나 고칠 것이 있을 때 그 자리에 적는다. */
export function FieldError({ children }: { children: ReactNode }) {
  return (
    <p role="alert" className="text-body-14 text-danger">
      {children}
    </p>
  );
}
