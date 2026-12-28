import { Link, NavLink, useLocation } from "react-router";
import type { Role } from "../api/auth";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { SearchBox } from "../search/SearchBox";
import { useSentence } from "../search/useSentence";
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
  /** 방송 자리와 이어지게 첫 화면에서만 어둡다. 찾은 결과는 밝다. */
  const isDark = useSentence() === "" && isHome;
  const isShopper = !member || member.role === "BUYER";

  return (
    <header
      // 휴대폰의 첫 화면에서는 이름 줄만 올라가고 찾는 칸은 위에 남는다.
      className={`sticky z-20 border-b border-gray-200 bg-white dark:border-dark-line dark:bg-dark-bg dark:text-dark-text ${isDark ? "dark" : ""} ${isHome ? "-top-14 md:top-0" : "top-0"}`}
    >
      <div
        // 찾는 칸의 폭을 정하고 양옆을 똑같이 나눠, 로그인하거나 역할이 달라져도 칸이 가운데에서 움직이지 않는다.
        className={`mx-auto flex min-h-14 flex-wrap items-center px-4 md:min-h-16 ${browsing ? "max-w-300 md:px-8 dark:max-w-360 gap-x-1 md:grid md:gap-x-3 md:grid-cols-[minmax(0,1fr)_19rem_minmax(0,1fr)] lg:grid-cols-[minmax(0,1fr)_28rem_minmax(0,1fr)] xl:grid-cols-[minmax(0,1fr)_37.5rem_minmax(0,1fr)]" : "md:px-4"}`}
      >
        <div className="mr-auto flex min-h-14 items-center gap-x-1">
          {browsing && (
            <CategoryMenu className="-ml-2.5 lg:order-last lg:ml-3" />
          )}
          <Link
            to="/"
            className={`inline-flex min-h-11 items-center text-heading-24 font-extrabold text-brand-600 dark:text-dark-text ${FOCUS}`}
          >
            <span>
              SALGU
              <span className="ml-0.75 inline-block size-2 rounded-full bg-apricot" />
            </span>
          </Link>
        </div>
        {browsing && (
          <SearchBox
            className={
              isHome
                ? "max-md:order-last max-md:mb-2 max-md:w-full"
                : "max-md:hidden"
            }
          />
        )}
        <div className="flex items-center justify-end">
          {browsing && isShopper && (
            <Soon feature="R-812" className="mr-1 px-2.5!">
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
                // 메뉴가 둘이면 좁은 화면에서 그림까지 넣을 자리가 없다.
                className={length > 1 ? "max-lg:[&>svg]:hidden" : ""}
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
      </div>
    </header>
  );
}
