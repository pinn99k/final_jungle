import { useQuery } from "@tanstack/react-query";
import {
  type FocusEvent,
  type KeyboardEvent,
  useEffect,
  useRef,
  useState,
} from "react";
import { Link, NavLink } from "react-router";
import type { Member } from "../api/auth";
import { unreadCountQuery } from "../api/queries";
import { useNotificationSession } from "../notification/useNotificationSession";
import { RoleBadge } from "../ui/Badges";
import { koreanTime } from "../ui/format";
import {
  BellIcon,
  HeartIcon,
  NextIcon,
  NoticeIcon,
  OrdersIcon,
  SendIcon,
  UserIcon,
} from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { LogoutButton } from "./LogoutButton";

const ROW = `flex min-h-11 w-full items-center gap-2 rounded-lg px-3 text-body-15 font-medium hover:bg-gray-100 ${FOCUS}`;

/** 상단 바의 내 정보. 자주 누르지 않는 것은 펼쳐야 보인다. */
export function UserMenu({ member }: { member: Member }) {
  const box = useRef<HTMLDivElement>(null);
  const opener = useRef<HTMLButtonElement>(null);
  const [open, setOpen] = useState(false);
  // 운영자에게 가는 알림은 아직 없다.
  const hasNotifications = member.role !== "ADMIN";
  const session = useNotificationSession();
  const { data } = useQuery({
    ...unreadCountQuery(member.id, session.token),
    enabled: hasNotifications && !session.lost,
  });
  const unread = session.lost ? 0 : (data?.count ?? 0);
  const roleBadge = session.lost ? null : <RoleBadge role={member.role} />;

  /** 로그아웃을 확인하거나 묻는 동안에는 닫지 않는다. 묻는 창과 실패했다는 글이 이 안에 있다. */
  const close = () => {
    if (box.current?.querySelector("[aria-busy=true], dialog[open]")) return;
    setOpen(false);
  };

  useEffect(() => {
    if (!open) return;
    const closeOutside = ({ target }: PointerEvent) => {
      if (!box.current?.contains(target as Node)) close();
    };
    document.addEventListener("pointerdown", closeOutside);
    return () => document.removeEventListener("pointerdown", closeOutside);
  }, [open]);

  const closeOnEscape = ({ key }: KeyboardEvent) => {
    if (key !== "Escape" || box.current?.querySelector("dialog[open]")) return;
    close();
    opener.current?.focus();
  };
  const closeOnLeave = ({ currentTarget, relatedTarget }: FocusEvent) => {
    if (relatedTarget && !currentTarget.contains(relatedTarget)) close();
  };

  return (
    <div
      ref={box}
      onKeyDown={closeOnEscape}
      onBlur={closeOnLeave}
      className="relative flex items-center gap-1"
    >
      {roleBadge && <span className="hidden lg:flex">{roleBadge}</span>}
      <button
        ref={opener}
        type="button"
        aria-expanded={open}
        aria-label={
          unread > 0 ? `내 정보, 안 읽은 알림 ${unread}개` : "내 정보"
        }
        title="내 정보"
        onClick={() => (open ? close() : setOpen(true))}
        className={`relative inline-flex min-h-11 min-w-11 items-center justify-center gap-1.5 rounded-lg px-2 text-body-15 font-medium hover:bg-gray-100 ${FOCUS}`}
      >
        <UserIcon />
        {unread > 0 && (
          // 버튼 위에 겹쳐, 수가 생기거나 사라져도 상단 바가 움직이지 않는다.
          <span
            aria-hidden="true"
            className="absolute top-0.5 left-5 min-w-5 rounded-full bg-danger px-1 text-center text-caption-12 leading-5 font-bold text-white tabular-nums"
          >
            {unread > 99 ? "99+" : unread}
          </span>
        )}
        <NextIcon
          className={`size-4 max-lg:hidden ${open ? "-rotate-90" : "rotate-90"}`}
        />
      </button>
      {open && (
        <div className="account-menu absolute top-full right-0 mt-2 grid w-56 gap-1 rounded-2xl border border-gray-200 bg-white p-2 shadow-float">
          <p className="flex min-w-0 items-center gap-2 border-b border-gray-200 px-3 py-3 text-title-16 font-bold">
            <span className="truncate">{member.nickname}</span>
            {roleBadge}
          </p>
          {member.expiresAt && (
            <p className="px-3 py-1 text-caption-13 break-keep text-gray-500">
              임시 계정 · {koreanTime(member.expiresAt)}에 사라져요
            </p>
          )}
          {member.role === "BUYER" && (
            <NavLink to="/orders" onClick={close} className={ROW}>
              <OrdersIcon />내 주문
            </NavLink>
          )}
          {member.role === "BUYER" && (
            <NavLink to="/wishes" onClick={close} className={ROW}>
              <HeartIcon />
              찜한 상품
            </NavLink>
          )}
          {member.role === "BUYER" && (
            <NavLink to="/me" onClick={close} className={ROW}>
              <UserIcon />내 정보
            </NavLink>
          )}
          {(member.role === "BUYER" || member.role === "COMPANY") && (
            <NavLink
              to={member.role === "BUYER" ? "/inquiries" : "/seller/inquiries"}
              onClick={close}
              className={ROW}
            >
              <SendIcon />
              {member.role === "BUYER" ? "내 상품 문의" : "상품 문의함"}
            </NavLink>
          )}
          {(member.role === "COMPANY" || member.role === "SHOWHOST") && (
            <NavLink to="/recruitments" onClick={close} className={ROW}>
              <NoticeIcon />
              모집 글
            </NavLink>
          )}
          {hasNotifications && (
            <NavLink to="/notifications" onClick={close} className={ROW}>
              <BellIcon />
              알림
              {unread > 0 && (
                <span className="ml-auto text-body-14 font-bold text-danger tabular-nums">
                  {unread}
                  <span className="sr-only">개 안 읽음</span>
                </span>
              )}
            </NavLink>
          )}
          <LogoutButton
            member={member}
            className={`${ROW} disabled:text-gray-400`}
          />
          {/* 방송을 보거나 내보내는 화면에는 맨 아래 안내가 없어 여기에 둔다. 새 창이라 보던 방송이 남는다. */}
          <p className="flex flex-wrap gap-x-3 border-t border-gray-200 px-3 pt-1 text-caption-13 text-gray-500">
            {[
              ["/help", "고객센터"],
              ["/terms", "이용약관"],
              ["/privacy", "개인정보 처리방침"],
            ].map(([to, name]) => (
              <Link
                key={to}
                to={to}
                target="_blank"
                rel="noopener"
                className={`inline-flex min-h-11 items-center underline ${FOCUS}`}
              >
                {name}
              </Link>
            ))}
          </p>
        </div>
      )}
    </div>
  );
}
