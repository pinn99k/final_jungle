import {
  type FocusEvent,
  type KeyboardEvent,
  useEffect,
  useRef,
  useState,
} from "react";
import { NavLink } from "react-router";
import type { Member } from "../api/auth";
import {
  BellIcon,
  NextIcon,
  NoticeIcon,
  OrdersIcon,
  UserIcon,
} from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { LogoutButton } from "./LogoutButton";

const ROW = `flex min-h-11 w-full items-center gap-2 rounded-lg px-3 text-body-15 font-medium hover:bg-gray-100 ${FOCUS}`;

/** 상단 바의 내 정보. 자주 누르지 않는 것은 펼쳐야 보인다. */
export function UserMenu({ member }: { member: Member }) {
  const box = useRef<HTMLDivElement>(null);
  const opener = useRef<HTMLButtonElement>(null);
  const [open, setOpen] = useState(false);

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
      className="relative"
    >
      <button
        ref={opener}
        type="button"
        aria-expanded={open}
        aria-label="내 정보"
        title="내 정보"
        onClick={() => (open ? close() : setOpen(true))}
        className={`inline-flex min-h-11 min-w-11 items-center justify-center gap-1.5 rounded-lg px-2 text-body-15 font-medium hover:bg-gray-100 ${FOCUS}`}
      >
        <UserIcon />
        <NextIcon
          className={`size-4 max-lg:hidden ${open ? "-rotate-90" : "rotate-90"}`}
        />
      </button>
      {open && (
        <div className="account-menu absolute top-full right-0 mt-2 grid w-56 gap-1 rounded-2xl border border-gray-200 bg-white p-2 shadow-float">
          <p className="truncate border-b border-gray-200 px-3 py-3 text-title-16 font-bold">
            {member.nickname}
          </p>
          {member.role === "BUYER" && (
            <>
              <NavLink to="/orders" onClick={close} className={ROW}>
                <OrdersIcon />내 주문
              </NavLink>
              <Soon feature="R-009" className="justify-start! px-3!">
                <BellIcon />
                알림
              </Soon>
            </>
          )}
          {(member.role === "COMPANY" || member.role === "SHOWHOST") && (
            <NavLink to="/recruitments" onClick={close} className={ROW}>
              <NoticeIcon />
              모집 글
            </NavLink>
          )}
          <LogoutButton
            member={member}
            className={`${ROW} disabled:text-gray-400`}
          />
        </div>
      )}
    </div>
  );
}
