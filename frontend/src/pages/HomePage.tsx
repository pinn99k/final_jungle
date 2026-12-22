import { Link } from "react-router";
import { liveProducts, useBroadcasts } from "../api/broadcasts";
import { BroadcastCard } from "../components/BroadcastCard";
import { CardGrid } from "../components/CardGrid";
import { ProductCard } from "../components/ProductCard";

export function HomePage() {
  const { data: broadcasts = [] } = useBroadcasts();
  const live = broadcasts.filter((item) => item.status === "LIVE");
  const deals = liveProducts(live).filter((item) => item.remaining !== null);
  return (
    <div className="flex flex-col gap-12 p-4 lg:py-16">
      <CardGrid title="지금 라이브 중" empty="방송 목록은 준비 중이에요.">
        {live.map((broadcast) => (
          <BroadcastCard key={broadcast.id} broadcast={broadcast} />
        ))}
      </CardGrid>
      <CardGrid
        title="한정 딜 상품"
        action={
          <Link to="/products" className="flex min-h-11 items-center text-sm">
            전체 보기
          </Link>
        }
        empty="상품 목록은 준비 중이에요."
      >
        {deals.map((product) => (
          <ProductCard key={product.id} product={product} />
        ))}
      </CardGrid>
    </div>
  );
}
