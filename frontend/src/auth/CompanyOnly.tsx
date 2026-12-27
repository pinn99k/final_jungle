import type { ReactNode } from "react";
import { Notice } from "../ui/parts";
import { LoginLink } from "./LoginLink";
import { useMember } from "./member";

/** 기업에게만 보이는 화면. 막는 것은 서버가 하고, 여기서는 안내만 한다. */
export function CompanyOnly({ children }: { children: ReactNode }) {
  const member = useMember();

  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (member === null) {
    return (
      <div className="text-center">
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LoginLink />
      </div>
    );
  }
  if (member.role !== "COMPANY") {
    return <Notice>기업만 볼 수 있는 화면이에요.</Notice>;
  }
  return children;
}
