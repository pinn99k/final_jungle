import { Link, NavLink } from "react-router";

const menus = [
  { to: "/", label: "홈" },
  { to: "/orders", label: "내 주문" },
  { to: "/login", label: "로그인" },
];

const tones = {
  light: {
    bar: "border-gray-200",
    active: "font-bold",
    idle: "text-gray-500",
  },
  dark: {
    bar: "border-dark-line",
    active: "font-bold",
    idle: "text-dark-muted",
  },
};

type Props = { tone?: keyof typeof tones; menu?: boolean };

export function TopBar({ tone = "light", menu = true }: Props) {
  const { bar, active, idle } = tones[tone];
  return (
    <header
      className={`flex h-14 shrink-0 items-center justify-between gap-2 border-b px-4 lg:h-16 lg:px-8 ${bar}`}
    >
      <Link
        to="/"
        className="flex min-h-11 items-center text-lg tracking-[0.1em] sm:tracking-[0.2em]"
      >
        TCOMUSE
      </Link>
      {menu && (
        <nav aria-label="주 메뉴" className="flex text-sm lg:gap-4">
          {menus.map(({ to, label }) => (
            <NavLink
              key={to}
              to={to}
              className={({ isActive }) =>
                `flex min-h-11 min-w-11 items-center justify-center px-2 ${isActive ? active : idle}`
              }
            >
              {label}
            </NavLink>
          ))}
        </nav>
      )}
    </header>
  );
}
