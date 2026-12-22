import { Outlet } from "react-router";

// 기업·쇼호스트 관리 화면 틀. 메뉴와 모바일 서랍은 1월에 만든다.
export function ConsoleLayout() {
  return (
    <div className="flex min-h-dvh">
      <aside className="hidden w-60 shrink-0 border-r border-gray-200 p-4 lg:block">
        <p className="text-lg tracking-[0.2em]">TCOMUSE</p>
      </aside>
      <main className="max-w-[1600px] flex-1">
        <Outlet />
      </main>
    </div>
  );
}
