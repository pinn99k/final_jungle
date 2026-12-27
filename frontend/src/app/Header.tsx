import { Link, NavLink, useLocation } from "react-router";
import type { Role } from "../api/auth";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { SearchBox } from "../search/SearchBox";
import { CartIcon, ProductsIcon, StudioIcon, UserIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { CategoryMenu } from "./CategoryMenu";
import { UserMenu } from "./UserMenu";

/** 늘 보이는 일터. 숨기는 것은 안내일 뿐이고 막는 것은 서버가 한다. */
const MENU: Record<Role, [string, string, typeof UserIcon?][]> = {
  BUYER: [],
  SHOWHOST: [["/studio", "내 방송", StudioIcon]],
  COMPANY: [
    ["/studio", "내 방송", StudioIcon],
    ["/products", "상품", ProductsIcon],
  ],
  ADMIN: [["/admin", "운영"]],
};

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
        `inline-flex min-h-11 min-w-11 items-center justify-center gap-1.5 px-2 text-body-15 hover:underline sm:px-3 ${FOCUS} ${isActive ? "font-bold" : "font-medium"} ${className}`
      }
    >
      {Icon && <Icon />}
      {children}
    </NavLink>
  );
}

/** browsing은 상품과 방송을 둘러보는 밝은 화면이다. 방송을 보는 동안에는 다른 곳으로 이끄는 찾는 칸과 장바구니를 뺀다. */
export function Header({ browsing = false }: { browsing?: boolean }) {
  const member = useMember();
  const fromHere = useFromHere();
  const isHome = useLocation().pathname === "/" && browsing;
  const isShopper = !member || member.role === "BUYER";

  return (
    <header
      // 휴대폰의 첫 화면에서는 이름 줄만 올라가고 찾는 칸은 위에 남는다.
      className={`sticky z-20 border-b border-gray-200 bg-white dark:border-dark-line dark:bg-dark-bg ${isHome ? "-top-14 md:top-0" : "top-0"}`}
    >
      <div className="mx-auto flex min-h-14 max-w-300 flex-wrap items-center gap-x-1 px-4 md:min-h-16 md:px-8 dark:max-w-none dark:md:px-4">
        <Link
          to="/"
          className={`${browsing ? "max-md:mr-auto" : "mr-auto"} inline-flex min-h-11 items-center text-heading-24 font-extrabold text-brand-600 dark:text-dark-text ${FOCUS}`}
        >
          SALGU
        </Link>
        {browsing && (
          <CategoryMenu className="max-md:order-first max-md:-ml-2 md:ml-4" />
        )}
        {browsing && (
          <SearchBox
            className={`md:mr-auto md:ml-4 md:w-full md:max-w-150 md:flex-1 ${isHome ? "max-md:order-last max-md:mb-2 max-md:w-full" : "max-md:hidden"}`}
          />
        )}
        {browsing && isShopper && (
          <Soon feature="R-812" className="px-2.5!">
            <CartIcon />
            <span className="sr-only">장바구니</span>
          </Soon>
        )}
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
        {member && <UserMenu key={member.id} member={member} />}
      </div>
    </header>
  );
}
