import { Link, Outlet } from "react-router";

export function ShopLayout() {
  return (
    <div className="min-h-dvh bg-white">
      <header className="flex h-14 items-center justify-between border-b border-gray-200 px-4 lg:h-16 lg:px-8">
        <Link to="/" className="text-lg tracking-[0.2em]">
          TCOMUSE
        </Link>
        <Link to="/login" className="flex min-h-11 items-center text-sm">
          로그인
        </Link>
      </header>
      <main className="mx-auto max-w-[1200px]">
        <Outlet />
      </main>
    </div>
  );
}
