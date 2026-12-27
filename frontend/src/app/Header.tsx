import { useLocation } from "react-router";
import type { Role } from "../api/auth";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import { SearchBox } from "../search/SearchBox";
import {
  BellIcon,
  CartIcon,
  OrdersIcon,
  ProductsIcon,
  StudioIcon,
  UserIcon,
} from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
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

/** 누구에게나 보이는 메뉴. 첫 화면의 구역으로 간다. */
function BrowseMenu() {
  return (
    <nav aria-label="둘러보기" className="hidden items-center xl:flex">
      {[
        ["/", "라이브"],
        ["/#popular", "인기 상품"],
        ["/#new", "새 상품"],
      ].map(([to, name]) => (
        <Link
          key={to}
          to={to}
          className={`inline-flex min-h-11 items-center px-3 text-title-16 font-bold hover:text-brand-600 ${FOCUS}`}
        >
          {name}
        </Link>
      ))}
      <Soon feature="R-207" className="ml-2">
        지난 방송
      </Soon>
    </nav>
  );
}

/** browsing은 상품과 방송을 둘러보는 밝은 화면이다. 방송을 보는 동안에는 다른 곳으로 이끄는 메뉴와 찾는 칸을 뺀다. */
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
          className={`mr-auto inline-flex min-h-11 items-center text-heading-24 md:mr-4 font-extrabold text-brand-600 dark:text-dark-text ${FOCUS}`}
        >
          SALGU
        </Link>
        {browsing && <BrowseMenu />}
        {browsing ? (
          <SearchBox
            className={`md:mx-4 md:flex-1 ${isHome ? "max-md:order-last max-md:mb-2 max-md:w-full" : "max-md:hidden"}`}
          />
        ) : (
          <span className="flex-1 max-md:hidden" />
        )}
        {browsing && isShopper && (
          <>
            <Soon feature="R-009" className="max-md:hidden px-2.5!">
              <BellIcon />
              <span className="sr-only">알림</span>
            </Soon>
            <Soon feature="R-812" className="max-md:hidden ml-1 px-2.5!">
              <CartIcon />
              <span className="sr-only">장바구니</span>
            </Soon>
          </>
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
        {member && (
          <>
            <span className="inline-flex items-center gap-1.5 px-2 text-body-14 text-gray-500 max-lg:hidden sm:px-3 dark:text-dark-muted">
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
