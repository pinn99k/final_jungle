import { Link } from "react-router";

// 로그인(#95)이 생기면 역할에 맞는 화면으로 바로 보낸다. 그 전에는 직접 고른다.
const roles = [
  {
    to: "/console/host/requests",
    name: "쇼호스트",
    text: "의뢰를 찾아 지원해요.",
  },
  {
    to: "/console/company/products",
    name: "기업",
    text: "상품을 올리고 방송을 맡겨요.",
  },
];

export function ConsoleHomePage() {
  return (
    <section className="flex flex-col gap-6 p-4 lg:py-16">
      <h1 className="text-2xl font-bold">관리 화면</h1>
      <ul className="grid gap-4 md:grid-cols-2">
        {roles.map(({ to, name, text }) => (
          <li key={to}>
            <Link
              to={to}
              className="flex flex-col gap-1 border border-gray-200 p-5"
            >
              <b>{name}</b>
              <span className="text-sm text-gray-500">{text}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
