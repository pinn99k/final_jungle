import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router";
import { myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { won } from "../ui/format";
import { FOCUS, LinkButton, Notice, PageTitle } from "../ui/parts";

export function PresenterProductsPage() {
  return (
    <CompanyOnly>
      <PageTitle action={<LinkButton to="/studio">내 방송</LinkButton>}>
        AI 방송하기
      </PageTitle>
      <Products />
    </CompanyOnly>
  );
}

function Products() {
  const mine = useQuery(myProductsQuery);
  if (!mine.isFetchedAfterMount) return <Notice>내 상품을 불러오는 중</Notice>;
  if (!mine.data || mine.isError)
    return (
      <Notice onRetry={() => void mine.refetch()}>
        내 상품을 불러오지 못했어요.
      </Notice>
    );
  const available = mine.data.filter((p) => p.stock > 0);
  if (!available.length)
    return (
      <Notice action={<LinkButton to="/products">내 상품으로</LinkButton>}>
        방송할 수 있는 상품이 없어요. 상품 등록과 재고를 확인해 주세요.
      </Notice>
    );
  return (
    <>
      <h2 className="text-heading-20 font-extrabold">
        방송할 상품을 골라 주세요
      </h2>
      <p className="mt-1 mb-5 text-body-14 text-gray-500 break-keep">
        상품 한 개의 3D와 대본을 확인한 뒤 PC에서 바로 방송할 수 있어요.
      </p>
      <ul className="grid grid-cols-2 gap-x-4 gap-y-6 md:grid-cols-3 lg:grid-cols-4">
        {available.map((p) => (
          <li key={p.id}>
            <Link
              className={`group block rounded-xl ${FOCUS}`}
              to={`/products/${p.id}/presenter`}
            >
              <img
                src={p.imageUrl}
                alt=""
                loading="lazy"
                className="aspect-square w-full rounded-xl bg-gray-50 object-contain"
              />
              <p className="mt-3 text-body-15 font-bold wrap-anywhere group-hover:underline">
                {p.name}
              </p>
              <p className="font-extrabold tabular-nums">{won(p.price)}</p>
              <p className="mt-1 text-caption-13 text-gray-500">
                재고 {p.stock.toLocaleString("ko-KR")}개 ·{" "}
                {p.modelUrl ? "3D 등록됨" : "사진 등록됨"}
              </p>
            </Link>
          </li>
        ))}
      </ul>
    </>
  );
}
