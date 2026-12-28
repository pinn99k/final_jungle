import type { ReactNode } from "react";
import { PageTitle } from "../ui/parts";

/** 로그인과 가입 화면의 가운데 상자. 휴대폰에서는 테두리가 없다. */
export function FormBox({
  title,
  children,
}: {
  title: string;
  children: ReactNode;
}) {
  return (
    <div className="mx-auto max-w-110 pt-4 md:mt-8 md:rounded-xl md:border md:border-gray-200 md:p-8">
      <PageTitle>{title}</PageTitle>
      {children}
    </div>
  );
}
