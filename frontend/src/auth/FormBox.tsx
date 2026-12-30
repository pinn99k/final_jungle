import type { ReactNode } from "react";
import soap from "../broadcast/home/soap.webp";
import desk from "../broadcast/home/desk.webp";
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
      <div className="account-photo" aria-hidden="true" data-joining={signup}>
        <img src={signup ? desk : soap} alt="" />
        <svg
          viewBox="0 0 56 50"
          fill="none"
          stroke="currentColor"
          strokeWidth="5"
          strokeLinecap="round"
        >
          <path d="M49 23 44 5M31 31 13 18M25 44 5 43" />
        </svg>
      </div>
      <section aria-labelledby="account-title" className="account-form">
        <h1 id="account-title">{title}</h1>
        {children}
      </section>
    </div>
  );
}
