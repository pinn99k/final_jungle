import { Link } from "react-router";

export function HomePage() {
  return (
    <section className="flex flex-col gap-6 p-4 lg:py-16">
      <h1 className="text-2xl font-bold">지금 방송 중</h1>
      <Link
        to="/live/42"
        className="flex min-h-11 items-center gap-3 border border-gray-200 p-4"
      >
        <span className="rounded-[2px] bg-signal px-2 py-0.5 text-xs font-bold text-white">
          LIVE
        </span>
        독도 토너 1+1, 오늘 방송에서만
      </Link>
      <Link to="/products/101" className="flex min-h-11 items-center underline">
        상품 상세 예시 보기
      </Link>
    </section>
  );
}
