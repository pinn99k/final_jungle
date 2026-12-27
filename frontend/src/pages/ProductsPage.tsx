import { useQuery } from "@tanstack/react-query";
import { myProductsQuery } from "../api/queries";
import { CompanyOnly } from "../auth/CompanyOnly";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { LinkButton, Notice, PageTitle } from "../ui/parts";

/** 기업이 올린 상품을 보는 화면. */
export function ProductsPage() {
  return (
    <CompanyOnly>
      <PageTitle
        action={
          <LinkButton to="/products/new" tone="primary">
            상품 올리기
          </LinkButton>
        }
      >
        상품
      </PageTitle>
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
  if (products.length === 0) {
    return (
      <Notice>
        올린 상품이 없어요. 상품을 올리면 첫 화면과 방송에서 보여 줄 수 있어요.
      </Notice>
    );
  }
  return (
    <ul className="divide-y divide-gray-200 border border-gray-200 bg-white">
      {products.map(({ id, name, imageUrl, price, stock }) => (
        <li key={id} className="flex items-center gap-4 p-4">
          <img
            src={imageUrl}
            alt=""
            className="size-16 bg-gray-100 object-cover md:size-20"
          />
          <div className="min-w-0 flex-1 break-keep wrap-anywhere">
            <b className="line-clamp-2 text-title-16">{name}</b>
            <span className="text-body-15 tabular-nums">{won(price)}</span>
          </div>
          <span className="shrink-0 text-body-14 tabular-nums">
            {stock > 0 ? (
              `재고 ${stock.toLocaleString()}개`
            ) : (
              <Badges soldOut />
            )}
          </span>
        </li>
      ))}
    </ul>
  );
}
