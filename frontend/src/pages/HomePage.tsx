import type { ReactNode } from "react";
import { useBroadcasts } from "../api/broadcasts";
import { isSample } from "../api/isSample";
import { sampleProducts } from "../api/sampleShop";
import { BroadcastCard } from "../components/BroadcastCard";
import { ProductCard } from "../components/ProductCard";

// 상품 목록 API(#96)를 붙이기 전에는 예시 실행에서만 채워진다.
const products = isSample ? sampleProducts : [];

export function HomePage() {
  const { data: broadcasts = [] } = useBroadcasts();
  const live = broadcasts.filter((item) => item.status === "LIVE");
  return (
    <div className="flex flex-col gap-12 p-4 lg:py-16">
      <Section title="지금 라이브 중" empty="방송 목록은 준비 중이에요.">
        {live.map((broadcast) => (
          <BroadcastCard key={broadcast.id} broadcast={broadcast} />
        ))}
      </Section>
      <Section title="한정 딜 상품" empty="상품 목록은 준비 중이에요.">
        {products.map((product) => (
          <ProductCard key={product.id} product={product} />
        ))}
      </Section>
    </div>
  );
}

type SectionProps = { title: string; empty: string; children: ReactNode[] };

function Section({ title, empty, children }: SectionProps) {
  return (
    <section className="flex flex-col gap-4">
      <h2 className="text-xl font-bold">{title}</h2>
      {children.length > 0 ? (
        <div className="grid grid-cols-2 gap-x-4 gap-y-8 lg:grid-cols-4 lg:gap-x-6">
          {children}
        </div>
      ) : (
        <p className="text-sm text-gray-500">{empty}</p>
      )}
    </section>
  );
}
