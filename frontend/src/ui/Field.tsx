import type { ReactNode } from "react";

type FieldProps = {
  label: string;
  /** 비워도 되는 칸. */
  optional?: boolean;
  /** 이름 아래에 적는 짧은 도움말. */
  hint?: string;
  children: ReactNode;
};

/** 이름이 늘 위에 보이는 입력 칸. 안에 INPUT 모양의 칸을 하나 넣는다. */
export function Field({ label, optional, hint, children }: FieldProps) {
  return (
    <label className="block">
      <span className="text-caption-13 font-bold">{label}</span>
      {optional && (
        <span className="ml-1 text-caption-13 text-gray-500">(선택)</span>
      )}
      {hint && (
        <span className="block text-caption-13 text-gray-500">{hint}</span>
      )}
      {children}
    </label>
  );
}

/** 보내지 못했거나 고칠 것이 있을 때 그 자리에 적는다. */
export function FieldError({ children }: { children: ReactNode }) {
  return (
    <p role="alert" className="text-body-14 text-danger">
      {children}
    </p>
  );
}
