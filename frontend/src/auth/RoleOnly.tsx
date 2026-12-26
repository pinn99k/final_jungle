import type { ReactNode } from "react";
import type { Role } from "../api/auth";
import { LinkButton, Notice } from "../ui/parts";
import { useMember } from "./member";

type Props = { role: Role; name: string; children: ReactNode };

/** 한 역할에게만 보이는 화면. 막는 것은 서버가 하고, 여기서는 안내만 한다. */
export function RoleOnly({ role, name, children }: Props) {
  const member = useMember();

  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (member === null) {
    return (
      <>
        <Notice>로그인해야 볼 수 있어요.</Notice>
        <LinkButton to="/login">로그인</LinkButton>
      </>
    );
  }
  if (member.role !== role) {
    return <Notice>{name}만 볼 수 있는 화면이에요.</Notice>;
  }
  return children;
}
