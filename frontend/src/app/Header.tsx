import { useState } from "react";
import { logout, type Role } from "../api/auth";
import { useFromHere } from "../auth/useFromHere";
import { useMember } from "../auth/member";
import { FOCUS } from "../ui/parts";
import { Link, NavLink } from "react-router";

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

const ITEM = `inline-flex min-h-11 items-center px-2 text-body-15 hover:underline sm:px-3 ${FOCUS}`;

function MenuLink({
  to,
  state,
  children,
}: {
  to: string;
  state?: unknown;
  children: string;
}) {
  return (
    <NavLink
      to={to}
      state={state}
      className={({ isActive }) =>
        `${ITEM} ${isActive ? "font-bold" : "font-medium"}`
      }
    >
      {children}
    </NavLink>
  );
}

export function Header() {
  const member = useMember();
  const fromHere = useFromHere();
  const [leaving, setLeaving] = useState(false);
  const [failed, setFailed] = useState(false);

  const leave = () => {
    setLeaving(true);
    setFailed(false);
    logout().then(
      // 내 주문 같은 것이 화면에 남지 않고 웹소켓도 새로 잇도록 처음부터 연다.
      () => location.reload(),
      () => {
        setFailed(true);
        setLeaving(false);
      },
    );
  };

  return (
    <header className="border-b border-gray-200 bg-white dark:border-dark-line dark:bg-dark-bg">
      <div className="mx-auto flex min-h-14 max-w-300 flex-wrap items-center gap-x-1 px-4 md:min-h-16 md:px-8 dark:max-w-none dark:md:px-4">
        <Link
          to="/"
          className={`mr-auto inline-flex min-h-11 items-center text-heading-20 font-bold ${FOCUS}`}
        >
          TCOMUSE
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
            <span className="px-2 text-body-14 text-gray-500 max-sm:hidden sm:px-3 dark:text-dark-muted">
              {member.nickname}
            </span>
            {/* 휴대폰의 방송 화면은 좁아서 뺀다. 다른 화면에서 로그아웃한다. */}
            <button
              type="button"
              className={`${ITEM} font-medium disabled:text-gray-400 dark:max-sm:hidden`}
              onClick={leave}
              disabled={leaving}
            >
              로그아웃
            </button>
          </>
        )}
        {failed && (
          <p
            role="alert"
            className="w-full pb-2 text-right text-body-14 text-danger dark:text-dark-danger"
          >
            로그아웃하지 못했어요. 다시 눌러 주세요.
          </p>
        )}
      </div>
    </header>
  );
}
