import { Link, NavLink, useLocation, useMatch } from "react-router";
import type { Role } from "../api/auth";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { useSentence } from "../search/useSentence";
import { SearchBox } from "../search/SearchBox";
import { CartIcon, ProductsIcon, StudioIcon, UserIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Wordmark } from "../ui/Wordmark";
import { Soon } from "../ui/Soon";
import { CategoryMenu } from "./CategoryMenu";
import { UserMenu } from "./UserMenu";
import "./shell.css";

const MENU: Record<Role, [string, string, typeof UserIcon?][]> = {
  BUYER: [],
  SHOWHOST: [["/studio", "내 방송", StudioIcon]],
  COMPANY: [
    ["/studio", "내 방송", StudioIcon],
    ["/products", "상품", ProductsIcon],
  ],
  ADMIN: [["/admin", "운영"]],
};

const SHOP = [
  ["/", "라이브"],
  ["/#popular-products", "인기 상품"],
  ["/#new-products", "신상품"],
  ["/labs", "실험실"],
] as const;

function ShopMenu() {
  const { pathname, hash } = useLocation();
  const sentence = useSentence();
  return (
    <nav aria-label="주요 메뉴" className="shop-menu">
      <CategoryMenu className="shop-category" />
      {SHOP.map(([to, label]) => (
        <Link
          key={to}
          to={to}
          className={FOCUS}
          aria-current={
            !sentence && pathname + hash === to ? "page" : undefined
          }
        >
          {label}
        </Link>
      ))}
    </nav>
  );
}

function StudioMenu({ company }: { company: boolean }) {
  const report = useMatch("/broadcasts/:id/report");
  return (
    <nav aria-label="스튜디오 메뉴" className="studio-menu">
      <NavLink
        className={FOCUS}
        to="/studio"
        data-parent={report ? true : undefined}
      >
        내 방송
      </NavLink>
      {company && (
        <NavLink className={FOCUS} to="/products">
          상품
        </NavLink>
      )}
      <NavLink className={FOCUS} to="/recruitments">
        모집 글
      </NavLink>
      <NavLink className={FOCUS} to="/broadcasts/comparison">
        성과 비교
      </NavLink>
    </nav>
  );
}

/** 상품을 찾는 화면, 운영 업무, 시청 중인 화면에서 같은 순서로 놓되 공간이 필요한 영상 위에는 검색을 두지 않는다. */
export function Header({ browsing = false }: { browsing?: boolean }) {
  const member = useMember();
  const fromHere = useFromHere();
  const { pathname } = useLocation();
  const isListing = pathname === "/" || pathname.startsWith("/categories");
  const studio =
    browsing &&
    (member?.role === "COMPANY" || member?.role === "SHOWHOST") &&
    (pathname.startsWith("/studio") ||
      pathname.startsWith("/recruitments") ||
      pathname.startsWith("/broadcasts/") ||
      pathname === "/products" ||
      pathname === "/products/new");
  const isShopper = !member || member.role === "BUYER";
  const login = pathname === "/login";
  return (
    <header
      data-market={browsing || undefined}
      className={`site-header sticky top-0 z-20 shrink-0 border-b border-gray-200 bg-white ${isListing ? "listing-header" : ""} ${studio ? "studio-header" : ""}`}
    >
      <div className="header-inner mx-auto flex items-center">
        <div className="header-brand flex items-center">
          <Link
            to="/"
            className={`inline-flex min-h-11 items-center rounded-lg ${FOCUS}`}
          >
            <Wordmark />
          </Link>
          {browsing && !studio && <ShopMenu />}
          {studio && <span className="studio-label">스튜디오</span>}
        </div>
        {studio && <StudioMenu company={member.role === "COMPANY"} />}
        {browsing && (
          <SearchBox
            className={isListing ? "max-md:order-last" : "max-md:hidden"}
          />
        )}
        <div className="header-tools flex items-center justify-end sm:gap-2">
          {browsing && isShopper && (
            <Soon feature="R-812" className="px-2.5!">
              <CartIcon />
              <span className="sr-only">장바구니</span>
            </Soon>
          )}
          {member &&
            !studio &&
            MENU[member.role].map(([to, name, Icon], _, { length }) => (
              <NavLink key={to} to={to} className={`header-link ${FOCUS}`}>
                {Icon && (
                  <Icon
                    className={length > 1 ? "size-5 max-xl:hidden" : "size-5"}
                  />
                )}
                {name}
              </NavLink>
            ))}
          {member === null && (
            <Link
              to={login ? "/signup" : "/login"}
              state={fromHere}
              className={`header-link ${FOCUS}`}
            >
              <UserIcon className="size-5" />
              {login ? "회원가입" : "로그인"}
            </Link>
          )}
          {member && <UserMenu key={member.id} member={member} />}
        </div>
      </div>
    </header>
  );
}
