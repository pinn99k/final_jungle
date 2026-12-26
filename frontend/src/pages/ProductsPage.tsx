import { useQuery } from "@tanstack/react-query";
import { myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { won } from "../ui/format";
import { LinkButton, Notice, PageTitle } from "../ui/parts";

/** 기업이 올린 상품을 보는 화면. */
export function ProductsPage() {
  return (
    <CompanyOnly>
      <PageTitle>상품</PageTitle>
      <div className="mb-4">
        <LinkButton to="/products/new">상품 올리기</LinkButton>
      </div>
      <MyProducts />
    </CompanyOnly>
  );
}

function MyProducts() {
  const { data: products, error, refetch } = useQuery(myProductsQuery);

  if (!products && error) {
    return <Notice onRetry={refetch}>{error.message}</Notice>;
  }
  if (!products) return <Notice>불러오는 중</Notice>;
  if (products.length === 0) return <Notice>올린 상품이 없어요.</Notice>;
  return (
    <ul className="grid gap-2">
      {products.map(({ id, name, imageUrl, price, stock }) => (
        <li
          key={id}
          className="flex items-center gap-3 rounded-lg border border-neutral-200 bg-white p-3"
        >
          <img src={imageUrl} alt="" className="size-16 rounded object-cover" />
          <div className="min-w-0 flex-1 wrap-anywhere">
            <b className="block">{name}</b>
            <span className="text-sm text-neutral-600">
              {won(price)} · 재고 {stock}개
            </span>
          </div>
        </li>
      ))}
    </ul>
  );
}
