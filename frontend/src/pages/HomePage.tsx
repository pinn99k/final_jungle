import { Link } from "react-router";
import { useBroadcasts } from "../api/broadcasts";
import { liveProducts } from "../api/deals";
import { isSample } from "../api/isSample";
import { useProducts } from "../api/products";
import { BroadcastCard } from "../components/BroadcastCard";
import { CardGrid } from "../components/CardGrid";
import { ProductCard } from "../components/ProductCard";

export function HomePage() {
  const { data: broadcasts = [] } = useBroadcasts();
  const { data: all = [] } = useProducts({
    q: "",
    category: "",
    sort: "default",
  });
  const live = broadcasts.filter((item) => item.status === "LIVE");
  const deals = liveProducts(live).filter((item) => item.remaining !== null);
  const dealIds = new Set(deals.map(({ id }) => id));
  // 위에 나온 딜 상품은 빼고 한 줄만 보여 준다.
  const products = all.filter(({ id }) => !dealIds.has(id)).slice(0, 4);
  return (
    <div className="flex flex-col gap-12 p-4 lg:py-16">
      <CardGrid
        title="지금 라이브 중"
        empty={
          isSample
            ? "지금 방송 중인 라이브가 없어요."
            : "방송 목록은 준비 중이에요."
        }
      >
        {live.map((broadcast) => (
          <BroadcastCard key={broadcast.id} broadcast={broadcast} />
        ))}
      </CardGrid>
      <CardGrid
        title="한정 딜 상품"
        empty={
          isSample
            ? "지금 진행 중인 한정 딜이 없어요."
            : "한정 딜은 준비 중이에요."
        }
      >
        {deals.map((product) => (
          <ProductCard key={product.id} product={product} />
        ))}
      </CardGrid>
      <CardGrid
        title="상품 둘러보기"
        action={
          <Link to="/products" className="flex min-h-11 items-center text-sm">
            전체 보기
          </Link>
        }
        empty="상품 목록은 준비 중이에요."
      >
        {products.map((product) => (
          <ProductCard key={product.id} product={product} />
        ))}
      </CardGrid>
    </div>
  );
}
