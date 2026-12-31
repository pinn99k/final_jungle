import type { ReactNode } from "react";
import { Notice } from "../ui/parts";
import { LoginLink } from "./LoginLink";
import { useMember } from "./member";

/** 소비자에게만 보이는 화면. 막는 것은 서버가 하고, 여기서는 안내만 한다. */
export function BuyerOnly({ children }: { children: ReactNode }) {
  const member = useMember();

  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (member === null) {
    return <Notice action={<LoginLink />}>로그인해야 볼 수 있어요.</Notice>;
  }
  if (member.role !== "BUYER") {
    return <Notice>소비자 계정으로만 볼 수 있는 화면이에요.</Notice>;
  }
  return children;
}
