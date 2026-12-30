import type { ReactNode } from "react";
import shopping from "./salgu-shopping.webp";
import welcome from "./salgu-welcome.webp";
import "./account.css";

/** 입력 화면이 짧아도 두 열의 중심을 맞춘다. 작은 화면은 입력 칸부터 보여 준다. */
export function FormBox({
  title,
  children,
  signup = false,
}: {
  title: string;
  children: ReactNode;
  signup?: boolean;
}) {
  return (
    <div className="account-layout">
      <div className="account-photo" aria-hidden="true">
        <img src={signup ? welcome : shopping} alt="" />
      </div>
      <section aria-labelledby="account-title" className="account-form">
        <h1 id="account-title">{title}</h1>
        {children}
      </section>
    </div>
  );
}
