import type { Role } from "../api/auth";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import { OrdersIcon, ProductsIcon, StudioIcon, UserIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Link, NavLink } from "react-router";
import { LogoutButton } from "./LogoutButton";

/** 역할마다 보이는 메뉴. 숨기는 것은 안내일 뿐이고 막는 것은 서버가 한다. */
const MENU: Record<Role, [string, string, typeof UserIcon?][]> = {
  BUYER: [["/orders", "내 주문", OrdersIcon]],
  SHOWHOST: [["/studio", "내 방송", StudioIcon]],
  COMPANY: [
    ["/studio", "내 방송", StudioIcon],
    ["/products", "상품", ProductsIcon],
  ],
  ADMIN: [["/admin", "운영"]],
};

const ITEM = `inline-flex min-h-11 items-center gap-1.5 px-2 text-body-15 hover:underline sm:px-3 ${FOCUS}`;

function MenuLink({
  to,
  state,
  icon: Icon,
  className = "",
  children,
}: {
  to: string;
  state?: unknown;
  icon?: typeof UserIcon;
  className?: string;
  children: string;
}) {
  return (
    <NavLink
      to={to}
      state={state}
      className={({ isActive }) =>
        `${ITEM} ${isActive ? "font-bold" : "font-medium"} ${className}`
      }
    >
      {Icon && <Icon />}
      {children}
    </NavLink>
  );
}

export function Header() {
  const member = useMember();
  const fromHere = useFromHere();

  return (
    <header className="sticky top-0 z-20 border-b border-gray-200 bg-white dark:border-dark-line dark:bg-dark-bg">
      <div className="mx-auto flex min-h-14 max-w-300 flex-wrap items-center gap-x-1 px-4 md:min-h-16 md:px-8 dark:max-w-none dark:md:px-4">
        <Link
          to="/"
          className={`mr-auto inline-flex min-h-11 items-center text-heading-24 font-extrabold text-brand-600 dark:text-dark-text ${FOCUS}`}
        >
          SALGU
        </Link>
        {member &&
          MENU[member.role].map(([to, name, icon], _, { length }) => (
            <MenuLink
              key={to}
              to={to}
              icon={icon}
              // 메뉴가 둘이면 휴대폰에서 그림까지 넣을 자리가 없어 두 줄이 된다.
              className={length > 1 ? "max-sm:[&>svg]:hidden" : ""}
            >
              {name}
            </MenuLink>
          ))}
        {member === null && (
          <MenuLink to="/login" state={fromHere} icon={UserIcon}>
            로그인
          </MenuLink>
        )}
        {member && (
          <>
            <span className="inline-flex items-center gap-1.5 px-2 text-body-14 text-gray-500 max-sm:hidden sm:px-3 dark:text-dark-muted">
              <UserIcon />
              {member.nickname}
            </span>
            {/* 휴대폰의 방송 화면은 좁아서 뺀다. 다른 화면에서 로그아웃한다. */}
            <LogoutButton
              member={member}
              className={`${ITEM} font-medium disabled:text-gray-400 dark:max-sm:hidden`}
            />
          </>
        )}
      </div>
    </header>
  );
}
