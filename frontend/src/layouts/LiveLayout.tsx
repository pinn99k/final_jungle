import { Outlet } from "react-router";
import { TopBar } from "./TopBar";

type Props = {
  /** 쇼핑 메뉴를 보일지. 방송하거나 관제하는 사람에게는 필요 없다. */
  menu: boolean;
};

export function LiveLayout({ menu }: Props) {
  return (
    <div className="flex h-dvh flex-col bg-dark-bg text-dark-text">
      <TopBar tone="dark" menu={menu} />
      <main className="min-h-0 flex-1">
        <Outlet />
      </main>
    </div>
  );
}
