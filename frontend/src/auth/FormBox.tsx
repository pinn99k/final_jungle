import type { ReactNode } from "react";

/** 로그인과 가입 화면의 가운데 상자. 휴대폰에서는 테두리가 없다. */
export function FormBox({
  title,
  children,
}: {
  title: string;
  children: ReactNode;
}) {
  return (
    <div className="mx-auto max-w-110 md:mt-6 md:rounded-xl md:border md:border-gray-200 md:p-8">
      <h1 className="mb-6 text-heading-24 font-extrabold md:text-heading-28">
        {title}
      </h1>
      {children}
    </div>
  );
}
