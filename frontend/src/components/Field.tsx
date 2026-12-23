import type { ReactNode } from "react";

type Props = { id: string; label: string; children: ReactNode };

// 입력칸 부품(TextField, TextAreaField, SelectField)이 같이 쓰는 이름표와 배치
export function Field({ id, label, children }: Props) {
  return (
    <div className="flex min-w-0 flex-col gap-2">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      {children}
    </div>
  );
}
