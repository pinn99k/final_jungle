import type { Role } from "../api/auth";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import { OrdersIcon, StudioIcon, TagIcon, UserIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Link, NavLink } from "react-router";
import { LogoutButton } from "./LogoutButton";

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

const ICONS: Record<string, typeof UserIcon> = {
  "/orders": OrdersIcon,
  "/studio": StudioIcon,
  "/products": TagIcon,
  "/login": UserIcon,
};

const ITEM = `inline-flex min-h-11 items-center gap-1.5 px-2 text-body-15 hover:underline sm:px-3 ${FOCUS}`;

function MenuLink({
  to,
  state,
  children,
}: {
  to: string;
  state?: unknown;
  children: string;
}) {
  const Icon = ICONS[to];
  return (
    <NavLink
      to={to}
      state={state}
      className={({ isActive }) =>
        `${ITEM} ${isActive ? "font-bold" : "font-medium"}`
      }
    >
      {Icon && <Icon className="size-6" />}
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
          MENU[member.role].map(([to, name]) => (
            <MenuLink key={to} to={to}>
              {name}
            </MenuLink>
          ))}
        {member === null && (
          <MenuLink to="/login" state={fromHere}>
            로그인
          </MenuLink>
        )}
        {member && (
          <>
            <span className="inline-flex items-center gap-1.5 px-2 text-body-14 text-gray-500 max-sm:hidden sm:px-3 dark:text-dark-muted">
              <UserIcon className="size-6" />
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
