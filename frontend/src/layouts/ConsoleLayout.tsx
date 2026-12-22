import { Menu } from "lucide-react";
import { Dialog } from "radix-ui";
import { useState } from "react";
import { Link, NavLink, Outlet } from "react-router";
import { isSample } from "../api/isSample";
import { Placeholder } from "../components/Placeholder";

const roles = {
  host: {
    name: "쇼호스트",
    menus: [
      { to: "/console/host/requests", label: "의뢰 마켓" },
      { to: "/console/host/broadcasts", label: "내 방송" },
    ],
  },
  company: {
    name: "기업",
    menus: [
      { to: "/console/company/products", label: "상품 관리" },
      { to: "/console/company/requests", label: "방송 의뢰" },
      { to: "/console/company/deals", label: "한정 딜" },
    ],
  },
};

type Role = keyof typeof roles;

// 넓은 화면은 왼쪽 메뉴, 좁은 화면은 버튼으로 여는 서랍 메뉴를 쓴다.
export function ConsoleLayout({ role }: { role: Role }) {
  const [open, setOpen] = useState(false);
  return (
    <div className="flex min-h-dvh flex-col bg-white lg:flex-row">
      <aside className="hidden w-60 shrink-0 border-r border-gray-200 p-4 lg:block">
        <SideMenu role={role} />
      </aside>
      <header className="flex h-14 items-center gap-2 border-b border-gray-200 px-2 lg:hidden">
        <Dialog.Root open={open} onOpenChange={setOpen}>
          <Dialog.Trigger
            aria-label="메뉴 열기"
            className="flex size-11 items-center justify-center"
          >
            <Menu size={18} strokeWidth={1.5} aria-hidden />
          </Dialog.Trigger>
          <Dialog.Portal>
            <Dialog.Overlay className="fixed inset-0 bg-black/50" />
            <Dialog.Content
              aria-describedby={undefined}
              className="fixed inset-y-0 left-0 w-60 bg-white p-4 text-gray-900"
            >
              <Dialog.Title className="sr-only">메뉴</Dialog.Title>
              <SideMenu role={role} onMove={() => setOpen(false)} />
            </Dialog.Content>
          </Dialog.Portal>
        </Dialog.Root>
        <p className="font-bold">{roles[role].name}</p>
      </header>
      <main className="max-w-[1600px] min-w-0 flex-1">
        {isSample ? <Outlet /> : <Placeholder title="관리 화면" />}
      </main>
    </div>
  );
}

function SideMenu({ role, onMove }: { role: Role; onMove?: () => void }) {
  const { name, menus } = roles[role];
  return (
    <div className="flex flex-col gap-6">
      <div>
        <Link
          to="/"
          className="flex min-h-11 items-center px-3 text-lg tracking-[0.2em]"
        >
          TCOMUSE
        </Link>
        <p className="px-3 text-[13px] text-gray-500">{name}</p>
      </div>
      <nav aria-label="관리 메뉴" className="flex flex-col gap-1 text-sm">
        {menus.map(({ to, label }) => (
          <NavLink
            key={to}
            to={to}
            onClick={onMove}
            className={({ isActive }) =>
              `flex min-h-11 items-center px-3 ${isActive ? "bg-gray-100 font-bold" : "text-gray-500"}`
            }
          >
            {label}
          </NavLink>
        ))}
      </nav>
      {/* 로그인(#95)이 생기면 뺀다. */}
      <Link
        to="/console"
        className="flex min-h-11 items-center px-3 text-sm text-gray-500"
      >
        역할 바꾸기
      </Link>
    </div>
  );
}
