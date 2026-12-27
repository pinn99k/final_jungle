import { useState } from "react";
import { logout, type Role } from "../api/auth";
import { useMember } from "../auth/member";
import { Button, LinkButton } from "../ui/parts";
import { Link } from "react-router";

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
    <header className="border-b border-neutral-200 bg-white dark:border-dark-line dark:bg-dark-bg">
      <div className="mx-auto flex max-w-5xl flex-wrap items-center gap-2 px-4 py-2 dark:max-w-none">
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
        {member && (
          <>
            <span className="text-sm text-neutral-600 dark:text-dark-muted dark:max-sm:hidden">
              {member.nickname}
            </span>
            {/* 휴대폰의 방송 화면은 좁아서 뺀다. 다른 화면에서 로그아웃한다. */}
            <Button
              tone="plain"
              className="dark:max-sm:hidden"
              onClick={leave}
              disabled={leaving}
            >
              로그아웃
            </Button>
          </>
        )}
        {failed && (
          <p
            role="alert"
            className="w-full text-right text-sm text-red-700 dark:text-dark-danger"
          >
            로그아웃하지 못했어요. 다시 눌러 주세요.
          </p>
        )}
      </div>
    </header>
  );
}
