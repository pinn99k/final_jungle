import { useState } from "react";
import { Link } from "react-router";
import { type Product, useCompanyProducts } from "../../api/products";
import { Badge } from "../../components/Badge";
import { ConsolePage } from "../../components/ConsolePage";
import { FilterButtons } from "../../components/FilterButtons";
import { Price } from "../../components/Price";
import { ProductImage } from "../../components/ProductImage";

const filters = [
  { value: "all", label: "전체" },
  { value: "onSale", label: "판매 중" },
  { value: "soldOut", label: "품절" },
] as const;

type Filter = (typeof filters)[number]["value"];

export function CompanyProductsPage() {
  const [filter, setFilter] = useState<Filter>("all");
  const { data = [] } = useCompanyProducts();
  const products = data.filter(
    ({ stock }) => filter === "all" || (stock === 0) === (filter === "soldOut"),
  );
  return (
    <ConsolePage
      title="상품 관리"
      action={
        <Link
          to="/console/company/products/new"
          className="flex min-h-11 items-center bg-brand-600 px-5 text-[15px] font-bold text-white"
        >
          상품 등록
        </Link>
      }
    >
      <FilterButtons
        label="상품 보기"
        options={filters}
        value={filter}
        onChange={setFilter}
      />
      {products.length > 0 ? (
        <table className="w-full text-left text-sm">
          <thead className="border-y border-gray-200 text-[13px] text-gray-500">
            <tr>
              <th className="py-3 font-normal">상품</th>
              <th className="hidden px-3 font-normal lg:table-cell">가격</th>
              <th className="px-3 text-right font-normal">재고</th>
              <th className="w-20 text-right font-normal">상태</th>
            </tr>
          </thead>
          <tbody>
            {products.map((product) => (
              <Row key={product.id} product={product} />
            ))}
          </tbody>
        </table>
      ) : (
        <p className="text-sm text-gray-500">
          {filter === "all"
            ? "아직 등록한 상품이 없어요. 상품 등록을 눌러 시작해 보세요."
            : "여기에 해당하는 상품이 없어요."}
        </p>
      )}
    </ConsolePage>
  );
}

// 좁은 화면에서는 가격 칸을 숨기고 상품 이름 아래에 둔다.
function Row({ product }: { product: Product }) {
  return (
    <tr className="border-b border-gray-200">
      <td className="py-2">
        <Link
          to={`/products/${product.id}`}
          className="flex min-h-14 items-center gap-3"
        >
          <ProductImage product={product} className="size-14" />
          <span className="flex min-w-0 flex-col gap-1">
            {product.name}
            <span className="lg:hidden">
              <Price product={product} />
            </span>
          </span>
        </Link>
      </td>
      <td className="hidden px-3 lg:table-cell">
        <Price product={product} />
      </td>
      <td className="px-3 text-right tabular-nums">
        {product.stock?.toLocaleString("ko-KR")}
      </td>
      <td className="text-right">
        {product.stock === 0 ? (
          <Badge tone="muted">품절</Badge>
        ) : (
          <Badge>판매 중</Badge>
        )}
      </td>
    </tr>
  );
}
