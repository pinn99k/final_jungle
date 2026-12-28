import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useCallback, useId, useState } from "react";
import { Link } from "react-router";
import type { ProductDetail } from "../api/products";
import { productQuery } from "../api/queries";
import { AddedBar } from "../cart/AddedBar";
import { BuyButtons } from "../cart/BuyButtons";
import { ProductActions } from "../cart/ProductActions";
import { useBuying } from "../cart/useBuying";
import { FactTable } from "../products/FactTable";
import { ProductPhotos } from "../products/ProductPhotos";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS, LinkButton, Missing, Notice } from "../ui/parts";

const CHECK_MS = 10_000;

/** 상품 상세. 로그인하지 않아도 본다. */
export function ProductPage({ id }: { id: number }) {
  const {
    data: product,
    error,
    refetch,
  } = useQuery({
    ...productQuery(id),
    // 끝난 방송으로 들어가지 않게, 방송 중이면 열어 둔 동안 다시 읽는다.
    refetchInterval: ({ state }) =>
      state.data?.broadcasts.length ? CHECK_MS : false,
    // 다른 창에 있다가 돌아오면 그사이 켜지거나 끝난 방송을 맞춘다.
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });

  if (!product) {
    if (error?.code === "NOT_FOUND") {
      return <Missing>없는 상품이에요.</Missing>;
    }
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  return <Product product={product} outdated={error !== null} />;
}

type ProductProps = {
  product: ProductDetail;
  /** 새로 읽지 못해 방송이 이미 끝났을 수 있다. */
  outdated: boolean;
};

function Product({ product, outdated }: ProductProps) {
  const { name, imageUrl, extraImageUrls, price, origin, broadcasts } = product;
  const buying = useBuying(product);
  const [buttons, buttonsSeen] = useSeen();
  return (
    <>
      {/* 넓은 화면에서는 왼쪽의 사진과 정보를 내려 읽는 동안 오른쪽의 가격과 구매가 남는다. */}
      <article className="grid grid-cols-1 gap-y-6 md:grid-cols-2 md:grid-rows-[auto_1fr] md:gap-x-10">
        <ProductPhotos name={name} urls={[imageUrl, ...extraImageUrls]} />
        <div className="min-w-0 md:sticky md:top-22 md:col-start-2 md:row-span-2 md:row-start-1 md:self-start">
          <p className="text-body-14 text-gray-500">
            {product.companyNickname}
          </p>
          <h1 className={`mt-1 font-bold ${NAME}`}>{name}</h1>
          {origin && <Origin {...origin} />}
          <p className="my-3 text-heading-28 font-extrabold tabular-nums">
            {won(price)}
          </p>
          <Badges onAir={broadcasts.length > 0} soldOut={product.soldOut} />
          <ProductActions buying={buying} buttons={buttons} />
          <Broadcasts broadcasts={broadcasts} outdated={outdated} />
        </div>
        <Details product={product} />
      </article>
      {/* 아래에 붙는 것. 담은 결과가 버튼을 가리지 않게 그 위에 쌓는다. */}
      <div className="sticky bottom-0 z-10">
        <div className="pb-2 empty:hidden md:ml-auto md:w-[calc(50%-1.25rem)] md:pb-4">
          <AddedBar added={buying.cart} />
        </div>
        {!buttonsSeen && (
          <div className="-mx-4 border-t border-gray-200 bg-white px-4 py-2 md:hidden">
            <BuyButtons buying={buying} />
          </div>
        )}
      </div>
    </>
  );
}

/** ref를 붙인 것이 화면에 거의 다 보이나. 위에 붙은 상단 바에 가린 것은 안 보이는 것으로 친다. */
function useSeen() {
  const [seen, setSeen] = useState(true);
  const ref = useCallback((node: Element | null) => {
    if (!node) return;
    const observer = new IntersectionObserver(
      (entries) => setSeen((entries.at(-1)?.intersectionRatio ?? 1) >= 0.9),
      { rootMargin: "-56px 0px 0px", threshold: 0.9 },
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, []);
  return [ref, seen] as const;
}

/** 이름과 원산지의 글자. 원산지는 이름보다 작거나 색이 다르면 안 된다(원산지표시법 시행규칙 별표 3). */
const NAME = "text-heading-20 break-keep wrap-anywhere md:text-heading-24";
const ORIGIN_ID = "origin";

function Origin({ label, value }: NonNullable<ProductDetail["origin"]>) {
  if (value) return <p className={`mt-1 ${NAME}`}>원산지 {value}</p>;
  return (
    <Link
      to={`#${ORIGIN_ID}`}
      // Link는 화면만 옮긴다. 초점도 옮겨야 화면 낭독기가 그 줄을 읽고, 탭이 거기서 이어진다.
      onClick={() =>
        document.getElementById(ORIGIN_ID)?.focus({ preventScroll: true })
      }
      className={`inline-flex min-h-11 items-center text-body-15 underline underline-offset-4 ${FOCUS}`}
    >
      원산지는 ‘{label}’에 있어요
    </Link>
  );
}

/** 기업이 적은 정보와 설명. 비어 있는 구역은 제목까지 뺀다. */
function Details({ product }: { product: ProductDetail }) {
  const { features, description, notices, origin } = product;
  return (
    <div className="mt-4 grid min-w-0 content-start gap-10 empty:hidden">
      {features.length > 0 && (
        <Section title="상품 정보">
          <FactTable facts={features} />
        </Section>
      )}
      {description && (
        <Section title="상품 설명">
          <p className="text-body-15 leading-relaxed break-keep wrap-anywhere whitespace-pre-line">
            {description}
          </p>
        </Section>
      )}
      {notices.length > 0 && (
        <Section title="필수 표기 정보">
          <FactTable
            facts={notices}
            anchor={origin ? { label: origin.label, id: ORIGIN_ID } : undefined}
          />
        </Section>
      )}
    </div>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  const id = useId();
  return (
    <section aria-labelledby={id}>
      <h2 id={id} className="mb-3 text-heading-20 font-bold">
        {title}
      </h2>
      {children}
    </section>
  );
}

function Broadcasts({
  broadcasts,
  outdated,
}: Pick<ProductDetail, "broadcasts"> & Pick<ProductProps, "outdated">) {
  return (
    <section
      aria-labelledby="product-broadcasts"
      className="mt-6 rounded-xl bg-gray-100 p-4 md:p-6"
    >
      <h2 id="product-broadcasts" className="mb-3 text-title-16 font-bold">
        이 상품이 나오는 방송
      </h2>
      {outdated && (
        <p role="status" className="mb-3 text-body-14 text-warning">
          새로 불러오지 못했어요. 방송이 끝났을 수 있어요.
        </p>
      )}
      {broadcasts.length === 0 ? (
        <p className="text-body-14">지금은 이 상품이 나오는 방송이 없어요.</p>
      ) : (
        <ul className="grid gap-4">
          {broadcasts.map(({ id, title, hostNickname }) => (
            <li key={id} className="grid gap-3">
              <div className="wrap-anywhere">
                <b className="block text-body-15">{title}</b>
                <span className="text-body-14">{hostNickname}</span>
              </div>
              <LinkButton
                to={`/broadcasts/${id}`}
                aria-label={`${title} 방송 들어가기`}
                className="min-h-14"
              >
                방송 들어가기
              </LinkButton>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
