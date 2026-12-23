import { Link, useParams } from "react-router";
import { useBroadcasts } from "../api/broadcasts";
import { isDeal, liveOffer } from "../api/deals";
import { type Product, useProduct } from "../api/products";
import { Badge } from "../components/Badge";
import { Button } from "../components/Button";
import { BuySheet } from "../components/BuySheet";
import { LiveBadge } from "../components/LiveBadge";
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
  return <ProductDetail product={product} />;
}

function ProductDetail({ product }: { product: Product }) {
  const { data: broadcasts = [] } = useBroadcasts();
  const offer = liveOffer(broadcasts, product.id);
  const deal = offer && isDeal(offer) ? offer : undefined;
  const selling = deal?.product ?? product;
  return (
    <article className="grid gap-6 p-4 lg:grid-cols-2 lg:gap-10 lg:py-16">
      <ProductImage product={product} className="aspect-square w-full" />
      <div className="flex flex-col gap-4">
        <p className="text-[13px] text-gray-500">{product.brand}</p>
        <h1 className="text-[28px] leading-tight font-bold">{product.name}</h1>
        <Price product={selling} />
        {deal && (
          <p className="flex items-center gap-2 text-sm tabular-nums">
            <Badge>한정 딜</Badge> 남은 수량 {deal.product.remaining}개
          </p>
        )}
        <BuySheet
          product={selling}
          remaining={deal ? deal.product.remaining : product.stock}
          broadcast={
            deal && { id: deal.broadcast.id, title: deal.broadcast.title }
          }
        />
        {offer && (
          <Link
            to={`/live/${offer.broadcast.id}`}
            className="flex min-h-14 items-center gap-3 border border-gray-200 px-4 text-sm"
          >
            <LiveBadge />
            <span className="min-w-0 flex-1 truncate">
              {offer.broadcast.title}
            </span>
            <b className="shrink-0">방송 보기</b>
          </Link>
        )}
      </div>
      {product.notices && (
        <section className="flex flex-col gap-4 border-t border-gray-200 pt-6 lg:col-span-2">
          <h2 className="text-xl font-bold">상품 정보</h2>
          <dl className="grid grid-cols-[112px_1fr] gap-x-4 gap-y-3 text-sm">
            {product.notices.map(({ name, value }) => (
              <div key={name} className="contents">
                <dt className="text-gray-500">{name}</dt>
                <dd className="min-w-0 break-words">{value}</dd>
              </div>
            ))}
          </dl>
        </section>
      )}
    </article>
  );
}
