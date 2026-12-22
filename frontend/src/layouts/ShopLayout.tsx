import { Outlet } from "react-router";
import { TopBar } from "./TopBar";

export function ShopLayout() {
  return (
    <div className="min-h-dvh bg-white">
      <TopBar />
      <main className="mx-auto max-w-[1200px]">
        <Outlet />
      </main>
    </div>
  );
}
