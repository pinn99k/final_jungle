import type { Role } from "../api/auth";
import { fetchDemo } from "../api/demo";
import { DevMemberPicker } from "../auth/DevMemberPicker";
import { useMember } from "../auth/member";
import { LinkButton } from "../ui/parts";
import { useLoad } from "../ui/useLoad";
import { Link } from "./router";

/** 역할마다 보이는 메뉴. 숨기는 것은 안내일 뿐이고 막는 것은 서버가 한다. */
const MENU: Record<Role, [string, string][]> = {
  BUYER: [["/orders", "내 주문"]],
  SHOWHOST: [["/studio", "내 방송"]],
  COMPANY: [
    ["/studio", "내 방송"],
    ["/products", "상품"],
  ],
  ADMIN: [["/admin", "운영"]],
};

export function Header() {
  const member = useMember();
  const { data: demo } = useLoad(fetchDemo);

  return (
    <header className="border-b border-neutral-200 bg-white">
      <div className="mx-auto flex max-w-5xl flex-wrap items-center gap-2 px-4 py-2">
        <Link to="/" className="mr-auto py-2 text-lg font-bold">
          TCOMUSE
        </Link>
        {member &&
          MENU[member.role].map(([to, name]) => (
            <LinkButton key={to} to={to}>
              {name}
            </LinkButton>
          ))}
        {member === null && <LinkButton to="/login">로그인</LinkButton>}
        {demo && member !== undefined && (
          <DevMemberPicker members={demo.members} />
        )}
      </div>
    </header>
  );
}
