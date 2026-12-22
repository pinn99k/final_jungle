import { useParams } from "react-router";
import { useProduct } from "../api/products";
import { Button } from "../components/Button";
import { BuySheet } from "../components/BuySheet";
import { Price } from "../components/Price";
import { ProductImage } from "../components/ProductImage";

// 조회 화면의 기준 예시: 기다림 → 실패 → 성공 순서로 나눠 그린다.
export function ProductPage() {
  const { id = "" } = useParams();
  const { data: product, isPending, error, refetch } = useProduct(id);

  if (isPending) return <p className="p-4">상품을 불러오는 중이에요.</p>;
  if (error) {
    return (
      <div className="flex flex-col items-start gap-4 p-4">
        <p role="alert">상품을 불러오지 못했어요. {error.message}</p>
        <Button variant="secondary" onClick={() => refetch()}>
          다시 시도
        </Button>
      </div>
    );
  }
  return (
    <article className="grid gap-6 p-4 lg:grid-cols-2 lg:gap-10 lg:py-16">
      <ProductImage product={product} className="aspect-square w-full" />
      <div className="flex flex-col gap-4">
        <p className="text-[13px] text-gray-500">{product.brand}</p>
        <h1 className="text-[28px] leading-tight font-bold">{product.name}</h1>
        <Price product={product} />
        <BuySheet product={product} />
      </div>
    </article>
  );
}
