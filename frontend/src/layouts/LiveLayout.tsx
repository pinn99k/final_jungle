import { Link, Outlet } from "react-router";

export function LiveLayout() {
  return (
    <div className="flex h-dvh flex-col bg-dark-bg text-dark-text">
      <header className="flex h-14 shrink-0 items-center border-b border-dark-line px-4 lg:h-16 lg:px-8">
        <Link
          to="/"
          className="flex min-h-11 items-center text-lg tracking-[0.2em]"
        >
          TCOMUSE
        </Link>
      </header>
      <main className="min-h-0 flex-1">
        <Outlet />
      </main>
    </div>
  );
}
